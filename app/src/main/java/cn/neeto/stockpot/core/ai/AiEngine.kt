package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerMath
import cn.neeto.stockpot.core.importer.BillParser
import cn.neeto.stockpot.core.importer.ImportEngine
import cn.neeto.stockpot.core.importer.TableImport
import cn.neeto.stockpot.core.importer.TableImportSpec
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Quote
import cn.neeto.stockpot.core.model.Rates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 把历史剪成接口能接受的样子。
 *
 * 两个坑都来自「截断」：取最近 N 条时，如果正好切在工具调用中间，
 * 就会剩下一条没有前因的 `tool` 消息，或者一条说了要调工具却没给结果的 assistant。
 * 前者接口直接 400（Messages with role 'tool' must be a response to a preceding
 * message with 'tool_calls'），后者会被当成没干完的活。
 * 这里按「一问一答一组工具」重新配对，配不上的整段丢掉，宁可少一点历史。
 */
internal fun sanitizeWire(messages: List<WireMessage>): List<WireMessage> {
    val out = mutableListOf<WireMessage>()
    var i = 0
    while (i < messages.size) {
        val msg = messages[i]
        val calls = msg.tool_calls
        if (msg.role == "assistant" && !calls.isNullOrEmpty()) {
            val need = calls.map { it.id }.filter { it.isNotBlank() }.toSet()
            val answers = mutableListOf<WireMessage>()
            var j = i + 1
            while (j < messages.size && messages[j].role == "tool") {
                answers += messages[j]
                j++
            }
            val got = answers.mapNotNull { it.tool_call_id }.filter { it.isNotBlank() }.toSet()
            if (need.isNotEmpty() && got.containsAll(need)) {
                out += msg
                out += answers
            } else if (!msg.content.isNullOrBlank()) {
                // 结果不齐：只保留它说的话，别让模型看到一个永远等不到结果的调用
                out += WireMessage(role = "assistant", content = msg.content)
            }
            i = j
            continue
        }
        // 没有前因的 tool：丢掉
        if (msg.role != "tool") out += msg
        i++
    }
    return out
}

/** 界面要的全部状态。一次只跑一件事，所以一个状态对象就够，不用事件总线。 */
data class AiState(
    val messages: List<ChatMessage> = emptyList(),
    val phase: Phase = Phase.IDLE,
    /** 正在干什么，显示在输入框上方：翻账单、看持仓… */
    val activity: String = "",
    val error: String? = null,
    val model: String = "",
    /** 会话已恢复/已保存 */
    val loaded: Boolean = false,
    /** 当前这一段对话的 id；还没发第一条消息时是 null */
    val currentId: String? = null,
    /** AI 想改但还没确认的改动。用户点「应用」才真的写进账本 */
    val pending: List<AiEdit> = emptyList(),
    /** 正等着用户回答的问题；不为空时界面弹出选择面板 */
    val ask: PendingAsk? = null,
) {
    enum class Phase {
        IDLE,

        /** 等第一个字 */
        THINKING,

        /** 正在出字 */
        STREAMING,

        /** 正在跑工具 */
        ACTING,

        /** 工具停下来等用户回答（底部选择面板开着） */
        WAITING,
    }

    val busy: Boolean get() = phase != Phase.IDLE
}

/**
 * agent 的心脏。
 *
 * 一次问答不是一个请求，而是一小段循环：问模型 → 它要工具 → 在本机跑 → 结果回灌 → 再问，
 * 直到它不再要工具、把话说完整。界面上看到的一串「翻账单 / 看持仓」就是这段循环的脚印，
 * 也是它跟聊天机器人最不一样的地方——**它真的去查了**。
 */
class AiEngine(
    private val scope: CoroutineScope,
    private val settingsStore: AiSettingsStore,
    private val chatStore: AiChatStore,
    private val ledgerProvider: () -> Ledger,
    private val quotesProvider: () -> Map<String, Quote>,
    private val ratesProvider: () -> Rates,
    /** 让 AI 也能改账本：走的还是界面那条存盘路径，写完立刻落盘、立刻同步 */
    private val ledgerWriter: (Ledger) -> Unit = {},
    /** 记忆：跨对话留下来的一几句事实 */
    private val memoryStore: AiMemoryStore? = null,
    /**
     * 把一张图做成物品图（原图 + 白边展示图）。AI 加物品时用，
     * 界面那边的编辑页走的是同一套处理。
     */
    private val itemPhoto: (suspend (itemId: String, path: String) -> Pair<String, String>?)? = null,    /**
     * 一次问答期间把进程按住（起前台服务）。应用退到后台时系统会把 cached 进程冻住，
     * 正在读的那条流就停在那儿，回来时全超时——那才叫「一进后台对话就挂」。
     */
    private val keepRunning: (Boolean) -> Unit = {},
) {

    private val llm = LlmClient()
    private val hub = McpHub()
    private val ids = AtomicLong(System.currentTimeMillis())

    private val _state = MutableStateFlow(AiState(model = settingsStore.state.value.model))
    val state: StateFlow<AiState> = _state.asStateFlow()

    /** 所有对话，最近的在最前面。历史抽屉直接读它 */
    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private var currentId: String? = null

    private var job: Job? = null

    /** 上一轮失败的原文。兜底用：弄清是「历史断了」还是「这次真的错了」 */
    private var lastFailure: String? = null

    /**
     * 这一轮请求的前缀。
     *
     * 上下文缓存是按「最长公共前缀」命中的：同一轮里每多提一次工具，如果都重新
     * `takeLast(n)` 截一遍历史，窗口一滑，前缀就变了，前面全得重算。
     * 所以在提问的那一刻冻住，后面只追加。
     */
    private var frozenPrefix: List<WireMessage>? = null

    /** 冻结时 wireHistory 的长度；之后新追加的都从这里切 */
    private var frozenOffset: Int = 0

    /**
     * 待确认的改动。放这儿而不是放 state 里，是因为 state 是给界面看的快照，
     * 这份是工具要读写的真身；界面通过 pushPending() 拿它。
     */
    private val pending = mutableListOf<AiEdit>()

    /** 这两样在会话里不持久化，重启后从界面消息重建 */
    private var wireHistory: MutableList<WireMessage> = mutableListOf()

    /** 正在跑工具的那条回复：工具把预览卡挂到它下面 */
    private var activeReplyId: String? = null

    /** 这一轮等用户回答的提问：完成它，模型那边的 await 就醒过来 */
    private var askReply: CompletableDeferred<AskReply?>? = null
    private var pendingAsk: PendingAsk? = null
    private class AskReply(val answers: Map<String, List<String>>, val skipped: Boolean)

    /** 工具在 IO 线程里挂好的预览卡，回到主线程再写进消息 */
    private val stagedQueue = ArrayList<Block.Import>()

    /** 这一轮用户带上来的图片路径：AI 加物品时当照片用 */
    private var roundPhotos: List<String> = emptyList()

    private val ctx = ToolContext(
        ledger = { pendingLedger() },
        stage = { edit -> addPending(edit) },
        latestPhoto = { roundPhotos.lastOrNull() },
        itemPhoto = itemPhoto,
        memory = memoryStore?.let { store ->
            AiMemoryAccess(
                list = { store.state.value },
                add = { store.add(it) },
                remove = { store.remove(it) },
            )
        },
        onSearchModelResolved = { model ->
            // 试出来的那个名字存回去：用户下次进来看到的就是能用的，不用再猜
            if (settingsStore.state.value.searchModel != model) {
                settingsStore.update { it.copy(searchModel = model) }
            }
        },
        quotes = quotesProvider,
        rates = ratesProvider,
        settings = { settingsStore.state.value },
        tables = { _state.value.messages.flatMap { it.attachments }.filter { it.isTable } },
        stageImport = { block -> synchronized(stagedQueue) { stagedQueue.add(block) } },
    )

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { chatStore.load() }
            _conversations.value = saved
            // 打开最近那一段，接着上次的话说；没有就停在新对话
            val recent = saved.firstOrNull()
            if (recent != null) {
                currentId = recent.id
                wireHistory = rebuildWire(recent.messages)
                _state.value = _state.value.copy(
                    messages = recent.messages,
                    currentId = recent.id,
                    model = settingsStore.state.value.model,
                )
            }
            // 待确认的改动是上一轮留下的：重启之后照样等用户点确认
            val staged = withContext(Dispatchers.IO) { chatStore.loadPending() }
            if (staged.isNotEmpty()) {
                pending.clear()
                // 老版本两个工具各发各的号，同毫秒初始化会撞 id；读盘时补号，顺手把文件改干净
                pending += AiEdits.withUniqueIds(staged)
                pushPending()
            }
            _state.value = _state.value.copy(loaded = true)
        }
    }

    /* ------------------------------ 对外动作 ------------------------------ */

    fun send(text: String, attachments: List<AiAttachment> = emptyList()) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return
        if (_state.value.busy) return
        val settings = settingsStore.state.value
        if (settings.baseUrl.isBlank() || settings.apiKey.isBlank()) {
            _state.value = _state.value.copy(error = "先去设置里填接口地址和密钥")
            return
        }

        // 第一条消息落下时才真正开一段对话：空对话不进历史，抽屉里就干净
        if (currentId == null) currentId = "c_" + System.currentTimeMillis()

        val userMessage = ChatMessage(
            id = nextId("u"),
            role = ChatMessage.ROLE_USER,
            blocks = listOf(Block.Text(trimmed)),
            attachments = attachments,
            at = System.currentTimeMillis(),
        )
        val reply = ChatMessage(
            id = nextId("a"),
            role = ChatMessage.ROLE_ASSISTANT,
            blocks = emptyList(),
            at = System.currentTimeMillis(),
            model = settings.model,
            status = MsgStatus.STREAMING,
        )
        _state.value = _state.value.copy(
            messages = _state.value.messages + userMessage + reply,
            error = null,
            phase = AiState.Phase.THINKING,
            model = settings.model,
            currentId = currentId,
        )
        // 图片走 data URL 一起发；文本文件把正文拼进这段话里——
        // 模型没有「读文件」这个动作，它只看得到字。
        // 表格（Excel / CSV）给的是摘要：表头 + 几行样例 + 列概况，完整内容留在本地等列映射确定后自己读
        val fileText = attachments.filter { !it.isImage }
            .joinToString("") { att ->
                if (att.isTable) {
                    "\n\n【附件：${att.name}（表格，${att.rows} 行）】\n" + AiFiles.tableDigest(att.path)
                } else {
                    val body = AiFiles.readText(att.path)
                    "\n\n【附件：${att.name}】\n```\n$body\n```"
                }
            }
        val images = attachments.filter { it.isImage }.mapNotNull { AiFiles.dataUrl(it.path) }
        // 工具里要拿到这一轮的图片：用户拍了张东西说「加进来」，模型调用 add_item
        // 时不用再问一句「图片在哪」，直接拿最后这张当照片
        roundPhotos = attachments.filter { it.isImage }.map { it.path }
        wireHistory += WireMessage(
            role = "user",
            content = trimmed + fileText + "\n\n" + runtimeSnapshot(),
            images = images,
        )
        // 这一轮的前缀就定在这儿：后面几轮工具调用只往后追加，不再重新截断历史。
        // 前缀一动，服务端的上下文缓存就整段作废——多轮工具调用最费 token 的正是这里
        freezePrefix(settings)

        keepRunning(true)
        job = scope.launch { runLoop(reply.id, settings) }
    }

    fun stop() {
        job?.cancel()
        job = null
        keepRunning(false)
        val messages = _state.value.messages.map { msg ->
            if (msg.status == MsgStatus.STREAMING) {
                msg.copy(
                    status = MsgStatus.CANCELLED,
                    blocks = msg.blocks.map { block ->
                        if (block is Block.Tool && block.state == ToolState.RUNNING) {
                            block.copy(state = ToolState.CANCELLED, summary = "已停止")
                        } else {
                            block
                        }
                    },
                )
            } else {
                msg
            }
        }
        askReply = null
        pendingAsk = null
        _state.value = _state.value.copy(messages = messages, phase = AiState.Phase.IDLE, activity = "", ask = null)
        persist()
    }

    /** 重发最后一条用户消息。出错之后最常见的动作就是「再试一次」。 */
    fun retry() {
        if (_state.value.busy) return
        val messages = _state.value.messages
        val lastUser = messages.lastOrNull { it.isUser } ?: return
        // 把上一次那轮失败的回答去掉，否则历史里会有两条对着同一个问题
        val lastUserIndex = messages.indexOf(lastUser)
        val kept = messages.take(lastUserIndex)
        _state.value = _state.value.copy(messages = kept, error = null)
        wireHistory = rebuildWire(kept)
        send(lastUser.answer, lastUser.attachments)
    }

    fun newChat() {
        if (_state.value.busy) stop()
        // 旧对话已经在每轮结束时落盘了，这里只要把指针挪开
        currentId = null
        _state.value = _state.value.copy(
            messages = emptyList(),
            error = null,
            phase = AiState.Phase.IDLE,
            activity = "",
            currentId = null,
            ask = null,
        )
        wireHistory = mutableListOf()
    }

    /** 从历史里打开一段对话。正在跑的那一轮先停掉，不然两个话题会串到一条线里 */
    fun openConversation(id: String) {
        if (currentId == id) return
        if (_state.value.busy) stop()
        val conv = _conversations.value.firstOrNull { it.id == id } ?: return
        currentId = id
        wireHistory = rebuildWire(conv.messages)
        _state.value = _state.value.copy(
            messages = conv.messages,
            error = null,
            phase = AiState.Phase.IDLE,
            activity = "",
            currentId = id,
            ask = null,
        )
    }

    /** 全部删掉：设置里那个「清空对话记录」用的，账本一条不动 */
    fun clearAllConversations() {
        if (_state.value.busy) stop()
        _conversations.value = emptyList()
        currentId = null
        wireHistory = mutableListOf()
        _state.value = _state.value.copy(
            messages = emptyList(),
            error = null,
            phase = AiState.Phase.IDLE,
            activity = "",
            currentId = null,
            ask = null,
        )
        scope.launch(Dispatchers.IO) { chatStore.save(emptyList()) }
    }

    /**
     * 云端同步补过内容之后重读一遍存档：历史抽屉要能立刻看到另一台设备聊的那几段。
     * 正在流式输出的这一段不换（换掉会把光标打断），只把列表刷新。
     */
    fun reloadConversations() {
        scope.launch(Dispatchers.IO) {
            val saved = chatStore.load()
            _conversations.value = saved
            val open = currentId ?: return@launch
            val mine = saved.firstOrNull { it.id == open } ?: return@launch
            // 只在这一轮没在跑的时候把消息换掉：跑着的时候换，replyId 会对不上
            if (_state.value.busy) return@launch
            wireHistory = rebuildWire(mine.messages)
            _state.value = _state.value.copy(messages = mine.messages)
        }
    }

    fun deleteConversation(id: String) {
        // 墓碑先记：云端和别的设备都有这一段，不记的话下次同步它自己就爬回来了
        scope.launch(Dispatchers.IO) { chatStore.markDeleted(id) }
        _conversations.value = _conversations.value.filter { it.id != id }
        if (currentId == id) {
            currentId = null
            wireHistory = mutableListOf()
            _state.value = _state.value.copy(
                messages = emptyList(),
                phase = AiState.Phase.IDLE,
                activity = "",
                currentId = null,
            )
        }
        scope.launch(Dispatchers.IO) { chatStore.save(_conversations.value) }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    /** 设置里换了接口，把状态里的模型名跟上，界面上显示的才不会还是旧的 */
    fun syncModel() {
        _state.value = _state.value.copy(model = settingsStore.state.value.model)
    }

    /* ------------------------------ 提问与导入 ------------------------------ */

    /** 用户点完选择面板：把答案交给正在等的那次 ask_user_question */
    fun answerAsk(answers: Map<String, List<String>>) {
        val deferred = askReply ?: return
        val cleaned = answers.entries
            .associate { (key, values) -> key to values.map { it.trim() }.filter { it.isNotEmpty() } }
            .filterValues { it.isNotEmpty() }
        _state.value = _state.value.copy(ask = null)
        deferred.complete(AskReply(cleaned, skipped = false))
    }

    /** 用户划掉 / 点了跳过：不回答，让模型自己决定下一步 */
    fun skipAsk() {
        val deferred = askReply ?: return
        _state.value = _state.value.copy(ask = null)
        deferred.complete(null)
    }

    /**
     * 用户点了预览卡上的「导入」：用和设置页导入同一套 [ImportEngine] 把这份表写进账本。
     * 重新按原表 + 当时的列映射解析，几秒后卡片翻成「已导入 N 笔」。
     */
    fun importBlock(blockId: String) {
        val block = _state.value.messages.flatMap { it.blocks }
            .filterIsInstance<Block.Import>()
            .firstOrNull { it.id == blockId } ?: return
        if (block.imported || block.importing || block.dismissed || block.superseded) return
        updateImportBlock(blockId) { it.copy(importing = true, error = "") }
        scope.launch {
            val rebuilt = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = File(block.tablePath).readBytes()
                    val spec = TableImport.specFromJson(block.specJson) ?: TableImportSpec(mode = "map")
                    if (block.mode == "auto" || spec.isAuto) {
                        val auto = BillParser.parseBytes(bytes)
                        if (!auto.detected || auto.rows.isEmpty()) error("表格已经认不出来了，请让 AI 重新整理一次")
                        auto
                    } else {
                        val rows = TableImport.readTable(bytes, block.fileName) ?: error("表格文件读不出来，可能已经损坏")
                        TableImport.buildBill(rows, spec, ledgerProvider().categories.map { it.path }).bill
                    }
                }
            }
            val bill = rebuilt.getOrElse { e ->
                updateImportBlock(blockId) { it.copy(importing = false, error = e.message ?: "读表格失败") }
                persist()
                return@launch
            }
            val outcome = runCatching {
                val current = ledgerProvider()
                val result = ImportEngine.apply(current, bill, block.fileName)
                ledgerWriter(result.ledger)
                result
            }.getOrElse { e ->
                updateImportBlock(blockId) { it.copy(importing = false, error = "写入账本失败：${e.message ?: "未知错误"}") }
                persist()
                return@launch
            }
            updateImportBlock(blockId) {
                it.copy(
                    importing = false,
                    imported = true,
                    added = outcome.added,
                    linkedRefunds = outcome.refundsLinked,
                    skippedDuplicates = outcome.duplicates,
                    ignored = outcome.ignored,
                )
            }
            persist()
        }
    }

    /** 用户点了「放弃」：这张预览作废，账本不动 */
    fun dismissImport(blockId: String) {
        updateImportBlock(blockId) { if (it.imported) it else it.copy(dismissed = true) }
        persist()
    }

    private fun updateImportBlock(blockId: String, transform: (Block.Import) -> Block.Import) {
        transformImports { if (it.id == blockId) transform(it) else it }
    }

    private fun transformImports(transform: (Block.Import) -> Block.Import) {
        val messages = _state.value.messages
        var changed = false
        val next = messages.map { msg ->
            if (msg.blocks.none { it is Block.Import }) return@map msg
            val blocks = msg.blocks.map { block ->
                if (block is Block.Import) {
                    val after = transform(block)
                    if (after != block) changed = true
                    after
                } else {
                    block
                }
            }
            msg.copy(blocks = blocks)
        }
        if (changed) _state.value = _state.value.copy(messages = next)
    }

    suspend fun testConnection(): String? = llm.ping(settingsStore.state.value)

    /* ------------------------------ 待确认改动 ------------------------------ */

    /** 真实账本叠上所有待确认改动。工具读数据用它，确认页预览也用它 */
    private fun pendingLedger(): Ledger =
        pending.fold(ledgerProvider()) { ledger, edit -> AiEdits.apply(ledger, edit) }

    private fun pushPending() {
        val snapshot = pending.toList()
        _state.value = _state.value.copy(pending = snapshot)
        scope.launch(Dispatchers.IO) { chatStore.savePending(snapshot) }
    }

    private fun addPending(edit: AiEdit) {
        // 一模一样的一处已经在箱子里了就别再加一遍：模型有时会把同一条说两遍
        val duplicate = pending.firstOrNull {
            it.action == edit.action &&
                it.entity == edit.entity &&
                it.targetId == edit.targetId &&
                it.fields == edit.fields
        }
        if (duplicate != null) return
        // id 是确认页列表的 key，也是「改一下 / 不要这处」的定位：绝不能和箱子里已有的重复
        pending += AiEdits.withUniqueIds(pending + edit).last()
        pushPending()
        // 待确认箱里的东西也算「过程」，落一次盘，切走再回来还在
        persist()
    }

    /** 用户改了一处：字段换了，重新算一遍标题 */
    fun updatePending(edit: AiEdit) {
        val index = pending.indexOfFirst { it.id == edit.id }
        if (index < 0) return
        pending[index] = edit
        pushPending()
    }

    fun removePending(id: String) {
        pending.removeAll { it.id == id }
        pushPending()
    }

    /** 全部放弃：账本一条没动过，这里只是把草稿扔掉 */
    fun rejectPending() {
        pending.clear()
        pushPending()
    }

    /** 全部应用：按顺序叠到当前账本上，一次落盘 */
    fun applyPending(): Int {
        if (pending.isEmpty()) return 0
        var ledger = ledgerProvider()
        pending.forEach { edit -> ledger = AiEdits.apply(ledger, edit) }
        ledgerWriter(ledger)
        val count = pending.size
        pending.clear()
        pushPending()
        persist()
        return count
    }

    /** 还有几处没确认——界面上的「检查」条靠它决定显不显示 */
    val pendingCount: Int get() = pending.size

    /** 设置页删记忆走这里：工具删是模型自己决定的，这条是人点的 */
    fun forgetMemory(id: String) {
        memoryStore?.remove(id)
    }

    /** 从接口自己的 /v1/models 里取可选模型：名字各家长得不一样，挑比猜准 */
    suspend fun listModels(): Pair<List<String>, String?> = llm.models(settingsStore.state.value)

    suspend fun probeMcp(server: McpServer): Pair<Int, String?> = hub.probe(server)

    /* ------------------------------ 循环 ------------------------------ */

    private suspend fun runLoop(replyId: String, settings: AiSettings) {
        val tools = collectTools(settings)
        val system = systemPrompt(settings)
        var rounds = 0
        var recovered = false

        try {
            while (true) {
                val outcome = streamOnce(replyId, settings, system, tools)
                if (outcome == null) {
                    val why = lastFailure
                    // 兜底：如果接口是嫌历史里的工具上下文断了，而不是这次问得不对，
                    // 就把历史按正文重建、把这一轮擦干净再问一次。只重试一次，不至于打转
                    if (!recovered && why != null && looksLikeBrokenToolHistory(why)) {
                        recovered = true
                        lastFailure = null
                        wireHistory = rebuildWire(_state.value.messages.filter { it.id != replyId })
                        // 历史被重写过了，前缀得跟着重冻，不然切出来的是错位的一段
                        freezePrefix(settings)
                        updateReply(replyId) { it.copy(blocks = emptyList(), status = MsgStatus.STREAMING) }
                        _state.value = _state.value.copy(
                            phase = AiState.Phase.THINKING,
                            activity = "",
                            error = null,
                        )
                        continue
                    }
                    return // 被取消或者已经报错，streamOnce 自己写好了状态
                }

                if (outcome.calls.isEmpty()) {
                    finish(replyId, MsgStatus.DONE)
                    return
                }

                // 模型要调工具但已经绕了太多轮：停手，把控制权交回给人
                if (rounds >= settings.maxRounds) {
                    updateReply(replyId) { msg ->
                        msg.copy(
                            blocks = msg.blocks + Block.Error("工具调用超过 ${settings.maxRounds} 轮，先停在这里。可以让我少查一点再来一次。"),
                            status = MsgStatus.FAILED,
                        )
                    }
                    return
                }

                // 这一轮的 assistant 消息（带 tool_calls）要先回灌，模型才知道「我上一步点了什么」
                wireHistory += WireMessage(role = "assistant", content = outcome.content, tool_calls = outcome.calls)
                executeTools(replyId, outcome.calls, tools)
                rounds++
                _state.value = _state.value.copy(phase = AiState.Phase.THINKING, activity = "")
            }
        } catch (e: CancellationException) {
            // 被打断（用户点了停止、或页面被回收）：把这一条收个尾，别让界面永远停在「正在查」
            updateReply(replyId) { msg ->
                if (msg.status == MsgStatus.STREAMING) msg.copy(status = MsgStatus.CANCELLED) else msg
            }
            _state.value = _state.value.copy(phase = AiState.Phase.IDLE, activity = "")
            throw e
        } catch (e: Exception) {
            updateReply(replyId) { msg ->
                msg.copy(
                    blocks = msg.blocks + Block.Error(e.message ?: "出了点问题"),
                    status = MsgStatus.FAILED,
                )
            }
            _state.value = _state.value.copy(phase = AiState.Phase.IDLE, activity = "", error = e.message)
        } finally {
            persist()
            keepRunning(false)
        }
    }

    private class RoundOutcome(val content: String, val calls: List<WireToolCall>)

    /**
     * 跑一轮流式请求，把字打进去。返回这一轮要调的工具；返回 null 表示这轮不该再继续
     * （被取消、或者接口报错——两种情况都已经写进消息里了）。
     */
    private suspend fun streamOnce(
        replyId: String,
        settings: AiSettings,
        system: String,
        tools: List<AiTool>,
    ): RoundOutcome? {
        val startedAt = System.currentTimeMillis()
        var content = ""
        var calls: List<WireToolCall> = emptyList()
        var usage: TokenUsage? = null
        var reasoningStarted = 0L
        var reasoningIndex = -1
        // 正文和思考各自记一个块下标，流式时原地改那一块，而不是每来一个字就新加一块
        var textIndex = -1
        var failed: String? = null

        val payload = buildMessages(system, settings)
        llm.stream(settings, payload, tools).collect { event ->
            when (event) {
                is LlmEvent.Reasoning -> {
                    if (reasoningStarted == 0L) {
                        reasoningStarted = System.currentTimeMillis()
                        // 新一轮思考：插一块新的，上一轮的思考留在原处当过程记录
                        reasoningIndex = appendBlock(
                            replyId,
                            Block.Reasoning(text = event.delta, millis = 0),
                        )
                    } else {
                        reasoningIndex = appendToBlock(replyId, reasoningIndex, event.delta)
                    }
                    textIndex = -1
                    _state.value = _state.value.copy(phase = AiState.Phase.THINKING)
                }

                is LlmEvent.Text -> {
                    content += event.delta
                    if (textIndex >= 0) {
                        textIndex = appendToBlock(replyId, textIndex, event.delta)
                    } else {
                        textIndex = appendBlock(replyId, Block.Text(event.delta))
                    }
                    _state.value = _state.value.copy(phase = AiState.Phase.STREAMING)
                }

                is LlmEvent.Finished -> {
                    content = event.content
                    calls = event.calls
                    usage = event.usage
                    if (reasoningIndex >= 0 && reasoningStarted > 0L) {
                        val millis = System.currentTimeMillis() - reasoningStarted
                        updateBlock(replyId, reasoningIndex) { block ->
                            (block as? Block.Reasoning)?.copy(millis = millis) ?: block
                        }
                    }
                }

                is LlmEvent.Failed -> failed = event.message
            }
        }

        // 把这一轮的用量和耗时记到消息上：多轮累加，界面上小字显示
        val spent = System.currentTimeMillis() - startedAt
        if (usage != null || spent > 0) {
            updateReply(replyId) { msg ->
                msg.copy(
                    inputTokens = msg.inputTokens + (usage?.input ?: 0),
                    outputTokens = msg.outputTokens + (usage?.output ?: 0),
                    cachedTokens = msg.cachedTokens + (usage?.cached ?: 0),
                    elapsedMs = msg.elapsedMs + spent,
                )
            }
        }

        if (failed != null) {
            lastFailure = failed
            updateReply(replyId) { msg ->
                msg.copy(blocks = msg.blocks + Block.Error(failed), status = MsgStatus.FAILED)
            }
            _state.value = _state.value.copy(phase = AiState.Phase.IDLE, activity = "", error = failed)
            return null
        }
        // 一个字都没吐、也没要工具：接口通了但模型哑了，当成失败，别留一条空气泡
        if (content.isBlank() && calls.isEmpty() && _state.value.messages.any { it.id == replyId && it.blocks.isEmpty() }) {
            updateReply(replyId) { msg ->
                msg.copy(
                    blocks = listOf(Block.Error("模型没有回话。可能这次请求被内容审核拦了，换个说法再试。")),
                    status = MsgStatus.FAILED,
                )
            }
            _state.value = _state.value.copy(phase = AiState.Phase.IDLE)
            return null
        }
        return RoundOutcome(content, calls)
    }

    /**
     * 按顺序跑工具，一个跑完再跑下一个。
     *
     * 并行会快一点，但工具之间经常有依赖（先翻账单再算比例），而且界面上一次冒出三张卡
     * 同时转圈，人根本看不出它到底在干什么。慢一点、看得清，比快一点、看不懂强。
     */
    private suspend fun executeTools(replyId: String, calls: List<WireToolCall>, tools: List<AiTool>) {
        activeReplyId = replyId
        try {
            for (call in calls) {
                val name = call.function.name
                val args = runCatching {
                    Json.parseToJsonElement(call.function.arguments).let { it as? JsonObject }
                }.getOrNull() ?: JsonObject(emptyMap())

                // 提问走专门的通道：要弹面板、等用户回答，再接着跑
                if (name == AskTool.NAME) {
                    executeAsk(replyId, call, args)
                    continue
                }

                val tool = tools.firstOrNull { it.name == name }
                if (tool == null) {
                    // 模型编了个不存在的工具：告诉它，让它改，不要当场崩
                    appendBlock(
                        replyId,
                        Block.Tool(
                            id = call.id,
                            name = name,
                            title = name,
                            args = call.function.arguments,
                            result = "没有这个工具",
                            state = ToolState.FAILED,
                        ),
                    )
                    wireHistory += WireMessage(
                        role = "tool",
                        content = "没有名为 $name 的工具，可用的是：" + tools.joinToString("、") { it.name },
                        tool_call_id = call.id,
                    )
                    continue
                }

                val index = appendBlock(
                    replyId,
                    Block.Tool(id = call.id, name = name, title = stepTitle(tool, args), args = call.function.arguments),
                )
                _state.value = _state.value.copy(
                    phase = AiState.Phase.ACTING,
                    activity = activityText(tool),
                )

                val started = System.currentTimeMillis()
                val result = try {
                    // 写账本要落盘，别在主线程干
                    withContext(Dispatchers.IO) { tool.run(args, ctx) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ToolResult.Fail(e.message ?: "工具执行失败")
                }
                val millis = System.currentTimeMillis() - started

                val text = when (result) {
                    is ToolResult.Ok -> result.text
                    is ToolResult.Fail -> "错误：${result.text}"
                }
                updateBlock(replyId, index) { block ->
                    (block as? Block.Tool)?.copy(
                        state = if (result is ToolResult.Ok) ToolState.DONE else ToolState.FAILED,
                        result = text.take(12000),
                        summary = when (result) {
                            is ToolResult.Ok -> result.summary.ifBlank { "完成" }
                            is ToolResult.Fail -> result.text.take(40)
                        },
                        millis = millis,
                    ) ?: block
                }
                wireHistory += WireMessage(role = "tool", content = text.take(12000), tool_call_id = call.id)
                // 工具在 IO 线程里整理好的账单预览卡，回到主线程挂进这条回复
                flushStagedImports(replyId)
            }
        } finally {
            activeReplyId = null
        }
    }

    /**
     * 跑一次 ask_user_question：把问答卡挂进回复、状态里挂上待回答的提问（界面据此弹底部面板），
     * 然后挂起等用户点了选项再继续。用户跳过 / 停掉时也会走到 finally 把卡收好。
     */
    private suspend fun executeAsk(replyId: String, call: WireToolCall, args: JsonObject) {
        val questions = AskTool.parseQuestions(args)
        if (questions.isEmpty()) {
            appendBlock(
                replyId,
                Block.Tool(
                    id = call.id,
                    name = call.function.name,
                    title = "问你一件事",
                    args = call.function.arguments,
                    result = AskTool.BAD_FORMAT_TEXT,
                    state = ToolState.FAILED,
                    summary = "问题格式不对",
                ),
            )
            wireHistory += WireMessage(role = "tool", content = AskTool.BAD_FORMAT_TEXT, tool_call_id = call.id)
            return
        }
        val askId = call.id.ifBlank { nextId("ask") }
        val blockIndex = appendBlock(replyId, Block.Ask(id = askId, questions = questions))
        val deferred = CompletableDeferred<AskReply?>()
        askReply = deferred
        val pending = PendingAsk(id = askId, replyId = replyId, blockIndex = blockIndex, questions = questions)
        pendingAsk = pending
        _state.value = _state.value.copy(phase = AiState.Phase.WAITING, activity = "等你选一下…", ask = pending)
        var resolved = false
        try {
            val reply = deferred.await()
            if (reply == null || reply.skipped) {
                updateBlock(replyId, blockIndex) { (it as? Block.Ask)?.copy(skipped = true) ?: it }
                wireHistory += WireMessage(role = "tool", content = AskTool.SKIPPED_TEXT, tool_call_id = call.id)
            } else {
                updateBlock(replyId, blockIndex) { (it as? Block.Ask)?.copy(answers = reply.answers) ?: it }
                wireHistory += WireMessage(
                    role = "tool",
                    content = AskTool.formatAnswers(questions, reply.answers),
                    tool_call_id = call.id,
                )
            }
            resolved = true
        } finally {
            askReply = null
            pendingAsk = null
            if (!resolved) {
                // 被停止 / 页面没了：问答卡收成「已跳过」，别在历史里挂着等回答
                updateBlock(replyId, blockIndex) { (it as? Block.Ask)?.copy(skipped = true) ?: it }
            }
            if (_state.value.ask != null) _state.value = _state.value.copy(ask = null)
        }
        _state.value = _state.value.copy(phase = AiState.Phase.THINKING, activity = "")
    }

    /** 把工具整理好的导入预览卡挂进回复，同一轮里更早的待导入预览标记为「已被替换」 */
    private fun flushStagedImports(replyId: String) {
        val queued = synchronized(stagedQueue) { stagedQueue.toList().also { stagedQueue.clear() } }
        if (queued.isEmpty()) return
        val ids = queued.map { it.id }.toSet()
        // 只在当前这条回复里替换旧的预览，前几轮的卡还能各自导入
        updateReply(replyId) { msg ->
            msg.copy(
                blocks = msg.blocks.map { block ->
                    if (block is Block.Import && !block.imported && !block.dismissed && block.id !in ids) {
                        block.copy(superseded = true)
                    } else {
                        block
                    }
                },
            )
        }
        queued.forEach { appendBlock(replyId, it) }
    }

    /* ------------------------------ 消息更新 ------------------------------ */

    private fun appendBlock(replyId: String, block: Block): Int {
        var index = 0
        updateReply(replyId) { msg ->
            index = msg.blocks.size
            msg.copy(blocks = msg.blocks + block)
        }
        return index
    }

    /** 往指定块后面接字，返回它现在的下标（下标不会变，但流式里统一按返回值传下去） */
    private fun appendToBlock(replyId: String, index: Int, delta: String): Int {
        updateBlock(replyId, index) { block ->
            when (block) {
                is Block.Text -> block.copy(text = block.text + delta)
                is Block.Reasoning -> block.copy(text = block.text + delta)
                else -> block
            }
        }
        return index
    }

    private fun updateBlock(replyId: String, index: Int, transform: (Block) -> Block) {
        updateReply(replyId) { msg ->
            if (index !in msg.blocks.indices) return@updateReply msg
            msg.copy(blocks = msg.blocks.toMutableList().also { it[index] = transform(it[index]) })
        }
    }

    private fun updateReply(replyId: String, transform: (ChatMessage) -> ChatMessage) {
        val messages = _state.value.messages
        val index = messages.indexOfFirst { it.id == replyId }
        if (index < 0) return
        _state.value = _state.value.copy(
            messages = messages.toMutableList().also { it[index] = transform(it[index]) },
        )
    }

    private fun finish(replyId: String, status: MsgStatus) {
        updateReply(replyId) { it.copy(status = status) }
        _state.value = _state.value.copy(phase = AiState.Phase.IDLE, activity = "", error = null)
        // 这一轮的最终回答进历史；中间的思考已经在一句话里体现，不用再带
        val answer = _state.value.messages.firstOrNull { it.id == replyId }?.answer.orEmpty()
        if (answer.isNotBlank()) wireHistory += WireMessage(role = "assistant", content = answer)
        persist()
    }

    private fun persist() {
        val messages = _state.value.messages
        val id = currentId ?: return
        if (messages.isEmpty()) return
        val conv = Conversation(
            id = id,
            title = AiChatStore.titleOf(messages),
            updatedAt = System.currentTimeMillis(),
            messages = messages.takeLast(60),
        )
        _conversations.value = (_conversations.value.filter { it.id != id } + conv)
            .sortedByDescending { it.updatedAt }
        scope.launch(Dispatchers.IO) { chatStore.save(_conversations.value) }
    }

    /** 接口在抱怨历史里的工具上下文，而不是这次的问题本身 */
    private fun looksLikeBrokenToolHistory(message: String): Boolean {
        val text = message.lowercase()
        return ("role 'tool'" in text || "role \"tool\"" in text || "tool_calls" in text) &&
            ("preceding" in text || "must be" in text || "sequence" in text || "followed" in text)
    }

    private fun nextId(prefix: String): String = "${prefix}_${ids.incrementAndGet()}"

    /* ------------------------------ 提示词 ------------------------------ */

    private fun buildMessages(system: String, settings: AiSettings): List<WireMessage> {
        val prefix = frozenPrefix
        if (prefix == null) {
            // 没有冻结（比如恢复会话后的第一次）：现场算一遍，顺便冻住
            freezePrefix(settings)
            return buildMessages(system, settings)
        }
        val tail = if (frozenOffset in 0..wireHistory.size) {
            wireHistory.subList(frozenOffset, wireHistory.size)
        } else {
            emptyList()
        }
        return listOf(WireMessage(role = "system", content = system)) + prefix + tail
    }

    /**
     * 冻住这一轮的前缀：只在这个时刻做一次截断和修补，之后不再动。
     * 工具结果、assistant 的 tool_calls 都追加在它后面，前缀字节不变，缓存才吃得满。
     */
    private fun freezePrefix(settings: AiSettings) {
        val turns = settings.historyTurns.coerceIn(2, 40)
        // 窗口别一轮一挪：历史超过「上限 + 余量」才整段丢掉一截。
        // 每轮都 takeLast(n) 的话，多聊几句之后前缀每轮都在动，缓存永远吃不满
        val slack = (turns / 2).coerceAtLeast(6)
        val keep = if (wireHistory.size <= turns + slack) wireHistory.size else turns
        frozenPrefix = sanitizeWire(wireHistory.takeLast(keep))
        frozenOffset = wireHistory.size
    }

    private fun rebuildWire(messages: List<ChatMessage>): MutableList<WireMessage> {
        val wire = mutableListOf<WireMessage>()
        messages.forEach { msg ->
            when {
                msg.isUser -> wire += WireMessage(role = "user", content = msg.answer)
                msg.status == MsgStatus.DONE && msg.answer.isNotBlank() ->
                    wire += WireMessage(role = "assistant", content = msg.answer)
            }
        }
        return wire
    }

    /**
     * 人设。写得具体一点，模型才不容易跑偏成「万能助手」：
     * 这里没有通用工具，只有一个人的账本。
     */
    private fun systemPrompt(settings: AiSettings): String {
        val skills = AiSkills.catalog(settings.skills)

        return buildString {
            appendLine("你是 Stockpot 里的记账助手，住在用户自己的账本里。")
            appendLine()
            appendLine("## 怎么说话")
            appendLine("- 像一个熟悉这份账本的人，不客套、不说「我来帮您」。")
            appendLine("- 先给结论再给解释。查账问题两三句话说完，需要细节时再展开。")
            appendLine("- 金额一律用元，两位小数。支出说「花了」，收入说「进了」。")
            appendLine("- 不要罗列你调了哪些工具、也不要复述工具返回的原文，用户看得到过程卡。")
            appendLine("- 不知道就说不知道。工具没返回的数字，一个都不要编。")
            appendLine()
            appendLine("## 怎么干活")
            appendLine("- 任何具体数字都必须来自工具。问「这个月花了多少」先调 summarize_month；问某笔消费调 search_entries。")
            appendLine("- **算数一律用 calc，不要心算**：加总、百分比、平均、差额，把算式写给它。" +
                "多笔金额相加尤其要走它——你自己加出来的数经常只差几十块，但看着很像对的。")
            appendLine("- 一次查不全就多查几次：先看汇总，再钻进最大的那个分类。这是正常的，别偷懒。")
            appendLine("- 账本里查得到的事，不要上网搜；账本里没有的（行情、政策、汇率）才用 web_search。")
            appendLine("- 你能改账本：记一笔、改一笔、删一笔；账户、项目、分类、规则的增删改；" +
                "还能把账归到项目、改「不计入合计/收起」标记、把退款抵到某笔支出上。**只有用户明确要求时才动手**。")
            appendLine("- **物品**（实物资产：相机、电脑、家电、球鞋…）：list_items 看清单和每天成本，" +
                "add_item/update_item/delete_item 增删改。用户发了一张照片说「把这个记进来」时，" +
                "add_item 默认用那张图当照片，并在本机抠成白边展示图——不用问他要图。")
            appendLine("- 所有改动都会先进「待确认箱」，用户在页面上点「应用」之后才真的写进账本。")
            appendLine("  所以你要说的是「已经准备好，去页面上确认」，**不要说「改好了」**——你还没有改。")
            appendLine("- 记账用 add_entry：金额按元，日期不传就是今天。改和删要先 search_entries 拿到 [#短id]，再拿着它去改。")
            appendLine("- **项目**：list_projects 就带每个项目的支出/收入合计和笔数；要看一个项目钱花在哪，用 project_detail" +
                "（分类、按月、按账户、明细）。按项目找账用 search_entries 的 project 参数；把账归组用 assign_project。")
            appendLine("- 还款、账户互转这类「钱动了但没花」的账，用 set_entry_flags 设 exclude=true；" +
                "重复导入的副本用 archive=true。批量改分类用 recategorize。")
            appendLine("- 规则：list_rules 看、add_rule/update_rule/delete_rule 改。规则只在导入账单时生效，不会回头改已有账目。")
            appendLine("- 退款：refund_pending 看还没配上的，link_refund 把退款抵到某笔支出（金额只算一次）。")
            appendLine("- **看表格 / 导入账单**：用户发来 Excel、CSV 这类表格附件（正文带【表格摘要】），或让你把某个文件整理成账单导入时：")
            appendLine("  1. 先看摘要里的表头、前几行和列概况，判断每列是什么、表头在第几行。")
            appendLine("  2. **拿不准就问，别猜**：用 ask_user_question 弹出底部选择面板（每个问题 2~5 个能直接点的具体选项）。" +
                "最该问的是：表头在哪一行、哪列是日期/时间、哪列是金额（还是支出/收入两列）、" +
                "正数金额代表支出还是收入、收支列里各种取值（支出/收入/不计收支/转账…）怎么对应、" +
                "金额单位是元还是分、哪些行不算账、分类列怎么对到账本现有分类、默认账户是什么。" +
                "一次最多问 4 个最关键的；能从摘要明确判断的不要问。")
            appendLine("  3. 问清楚后调用 stage_import 提交列映射（header_row / date_col / amount_col 等）；" +
                "微信、支付宝、iCost 的原始导出可以直接 mode=auto。工具会在本地解析全部行并生成一张导入预览卡片。")
            appendLine("  4. 如果 stage_import 报错（有行读不出、映射对不上）或结果不对，按提示调整映射或再问用户后重试；" +
                "同一轮新的预览会替换旧的。")
            appendLine("  5. 导入要由用户点卡片上的「导入」完成，你只是准备；告诉用户预览在下面、核对后点导入。" +
                "**不要在正文里逐行抄表格**，也不要声称「已经导入好了」。")
            appendLine("- 账户改动用 list_accounts 找 [#短id]；分类用 list_categories。")
            appendLine("- 删是不可逆的：用户说得含糊（「把那个删了」）就先问清楚是哪一笔，不要猜。")
            appendLine("- **不要说自己拿不到数据**：项目金额、按项目筛账、账户余额、持仓、退款都有对应的工具，" +
                "先调工具，真的没有再说明限制。")
            appendLine("- 遇到长期有效的信息（口味、作息、固定开销、称呼），或者用户说「记住」，就用 remember 存下来；一次一条。")
            appendLine("- 一次只改一件事。要改五笔就调五次，别攒成一个说不清的大改。")
            // 账本现状不放在这里：它会随着每一笔新账变化，而系统提示词在最前面，
            // 一改就整段缓存作废。这些数字改由每条提问末尾带过去（见 runtimeSnapshot）
            // 记忆放在技能前面：它是「这个人是谁」的一部分，比「怎么干活」更该先看到
            val memories = memoryStore?.state?.value.orEmpty()
            if (memories.isNotEmpty()) {
                appendLine()
                appendLine("## 你记得的事（用户让你长期记住的，回答时自然用上，不要每次都复述）")
                memories.takeLast(30).forEach { appendLine("- [${it.id}] ${it.text}") }
                appendLine("用户说「别记这个了」时用 forget 删掉对应那条；说过时了也主动删，别留着以后记岔。")
            }
            if (skills.isNotBlank()) {
                appendLine()
                appendLine("## 技能（对得上就先用 load_skill 取手册再动手）")
                appendLine(skills)
            }
            if (settings.extraPrompt.isNotBlank()) {
                appendLine()
                appendLine("## 用户自己加的规矩")
                appendLine(settings.extraPrompt.trim())
            }
        }
    }

    /**
     * 这次提问时点的账本快照，拼在用户那句话后面。
     *
     * 为什么不放系统提示：系统提示在消息数组最前面，是缓存前缀的头一段；
     * 账本一变（记账、导入、确认改动），前缀就变了，后面全部重算。
     * 放在最后一条用户消息的尾部，前面的前缀（人设 + 历史）仍然命中。
     */
    private fun runtimeSnapshot(): String {
        val ledger = ledgerProvider()
        val month = LedgerMath.latestMonth(ledger.entries, Fmt.currentMonth())
        val summary = LedgerMath.summarize(ledger.entries, month)
        return buildString {
            append("【账本现状】今天是 ").append(Fmt.today()).append('。')
            append(LedgerTools.coverage(ledger)).append("。")
            append("$month 概况：支出 ${Fmt.yuan(summary.expense)}，")
            append("收入 ${Fmt.yuan(summary.income)}，结余 ${Fmt.yuan(summary.net)}。")
            append("（这是提问时点的快照；要精确数字就调工具。）")
        }
    }

    /* ------------------------------ 工具拼装 ------------------------------ */

    private suspend fun collectTools(settings: AiSettings): List<AiTool> {
        val tools = mutableListOf<AiTool>()
        tools += LedgerTools.all(ctx)
        tools += CalcTool.all()
        // DeepSeek 那一路用主接口的 key，独立搜索服务的 key 可以不填
        val searchReady = settings.searchProvider == WebTools.SEARCH_DEEPSEEK ||
            settings.searchKey.isNotBlank()
        if (settings.webSearch && searchReady) {
            tools += WebTools.all()
        }
        tools += loadSkillTool(settings.skills)
        tools += WriteTools.all(ctx)
        tools += ItemTools.all(ctx)
        tools += ImportTools.all(ctx)
        tools += AskTool.tool()
        ctx.memory?.let { tools += MemoryTools.all(it) }
        tools += hub.tools(settings.mcpServers)
        return tools
    }

    /**
     * 技能目录已经在系统提示里了，这个工具只负责「把那一篇的正文取过来」。
     * 相比一次性把所有手册塞进提示，省下的上下文够多查两轮账。
     */
    private fun loadSkillTool(enabled: Set<String>): AiTool = AiTool(
        name = "load_skill",
        title = "取技能手册",
        desc = "按 id 取一篇技能手册（怎么把这个活干好）。系统提示里列了有哪些。",
        params = buildJsonObject {
            putJsonObject("skill") {
                put("type", "string")
                put("description", "技能 id")
                if (enabled.isNotEmpty()) {
                    put("enum", buildJsonArray { enabled.sorted().forEach { add(it) } })
                }
            }
        },
        required = listOf("skill"),
        kind = ToolKind.SKILL,
        run = { args, _ ->
            val id = args["skill"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val skill = AiSkills.byId(id)
            when {
                skill == null -> ToolResult.Fail("没有这个技能。可用的是：${enabled.joinToString("、")}")
                skill.id !in enabled -> ToolResult.Fail("这个技能没打开。")
                else -> ToolResult.Ok(skill.body, "${skill.name} 手册")
            }
        },
    )

    /** 工具卡标题：带上最关键的参数，一眼能看出它去查了什么 */
    private fun stepTitle(tool: AiTool, args: JsonObject): String {
        val keys = listOf("query", "category", "month", "account", "kind", "skill", "url", "name")
        val hint = keys.firstNotNullOfOrNull { key ->
            args[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }
        return if (hint != null) "${tool.title} · ${hint.take(20)}" else tool.title
    }

    private fun activityText(tool: AiTool): String = when (tool.kind) {
        ToolKind.LOCAL -> "正在翻账本…"
        ToolKind.WEB -> "正在上网查…"
        ToolKind.MCP -> "正在调 ${tool.title}…"
        ToolKind.SKILL -> "正在翻手册…"
    }
}
