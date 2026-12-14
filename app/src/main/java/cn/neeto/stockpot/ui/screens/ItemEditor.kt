package cn.neeto.stockpot.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.item.ItemFiles
import cn.neeto.stockpot.core.item.ItemMath
import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemKind
import cn.neeto.stockpot.core.model.ItemStatus
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.Chip
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.SheetActions
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 物品编辑：拍一张 / 从相册挑一张，生成白边展示图，再填价格和日期。
 *
 * 白边图在这时就生成好了（不是进列表才生成）：用户点保存前能看见成品，
 * 不满意可以调白边、重拍，或者干脆退回相框模式。
 * 生成走 [cn.neeto.stockpot.core.item.ItemCutout] 这个接口，不在界面里写算法。
 */
@Composable
fun ItemEditorSheet(
    vm: PotViewModel,
    item: Item?,
    onDismiss: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val itemId = remember(item?.id) { item?.id?.takeIf { it.isNotBlank() } ?: vm.newItemId() }
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var kind by remember { mutableStateOf(item?.kind ?: ItemKind.DIGITAL) }
    var priceText by remember { mutableStateOf(item?.price?.takeIf { it > 0 }?.let { Fmt.editYuan(it) } ?: "") }
    var boughtAt by remember { mutableStateOf(item?.boughtAt.orEmpty()) }
    var status by remember { mutableStateOf(item?.status ?: ItemStatus.IN_USE) }
    var usesText by remember { mutableStateOf(item?.uses?.takeIf { it > 0 }?.toString() ?: "") }
    var note by remember { mutableStateOf(item?.note.orEmpty()) }
    var photoName by remember { mutableStateOf(item?.photo.orEmpty()) }
    var cutoutName by remember { mutableStateOf(item?.cutout.orEmpty()) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    /** 「云端没成、已退回本机」这类提示，不是错误，用灰字 */
    var hint by remember { mutableStateOf<String?>(null) }
    var pickingDate by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    /** 关掉编辑页。新建到一半的（没保存）顺手把图删掉，别在 items/ 里留垃圾 */
    fun close() {
        if (item == null && !saved) {
            vm.discardItemImages(itemId, ItemFiles.sourceName(itemId), cutoutName)
        }
        onDismiss()
    }

    // 编辑已有物品时把原图读回来：「重新生成」要用它重算，
    // 否则改完设置回到老物品上，那个按钮是灰的，只能重拍一张
    LaunchedEffect(item?.photo) {
        val name = item?.photo.orEmpty()
        if (original == null && name.isNotEmpty()) {
            original = withContext(Dispatchers.IO) { ItemFiles.load(context, name) }
        }
    }

    // 编辑已有物品时，先把存好的展示图读出来
    val storedPreview by produceState<ImageBitmap?>(null, cutoutName, photoName) {
        value = withContext(Dispatchers.IO) {
            // cutout 可能指向一个已经被删掉的文件（重新生成后没保存），回落到原图
            (ItemFiles.load(context, cutoutName) ?: ItemFiles.load(context, photoName))?.asImageBitmap()
        }
    }

    fun renderCard(source: Bitmap) {
        scope.launch {
            busy = true
            error = null
            vm.makeItemCard(itemId, source).fold(
                onSuccess = { (card, name) ->
                    preview = card
                    cutoutName = name
                    photoName = ItemFiles.sourceName(itemId)
                    hint = vm.takeItemNote()
                    haptics(Haptic.Confirm)
                },
                onFailure = { error = it.message ?: "展示图没生成出来" },
            )
            busy = false
        }
    }

    fun loadPhoto(uri: Uri) {
        scope.launch {
            busy = true
            error = null
            vm.importItemPhoto(itemId, uri).fold(
                onSuccess = { bitmap ->
                    original = bitmap
                    preview = null
                    renderCard(bitmap)
                },
                onFailure = { error = it.message ?: "这张图读不出来" },
            )
            busy = false
        }
    }

    var shotUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = shotUri
        shotUri = null
        if (ok && uri != null) loadPhoto(uri)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) loadPhoto(uri)
    }

    fun shoot() {
        val dir = File(context.cacheDir, "shots").apply { mkdirs() }
        val file = File(dir, "shot-${System.currentTimeMillis()}.jpg").apply { createNewFile() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        shotUri = uri
        camera.launch(uri)
    }

    PotSheet(onDismiss = { close() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (item == null) "加一件物品" else "编辑物品",
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (item != null) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "删除",
                    tint = colors.danger,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { confirmingDelete = true },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 470.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // 展示图：还没图的时候这里就是两个入口按钮
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.panel2),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = preview?.asImageBitmap() ?: storedPreview
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        contentScale = ContentScale.Fit,
                    )
                    if (busy) {
                        CircularProgressIndicator(
                            Modifier.size(28.dp),
                            color = colors.brand,
                            strokeWidth = 2.dp,
                        )
                    }
                } else if (!busy) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("拍一张，自动抠成白底展示图", style = MaterialTheme.typography.bodySmall, color = colors.ink3)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PotPillButton(
                                text = "拍照",
                                icon = Icons.Outlined.CameraAlt,
                                onClick = {
                                    haptics(Haptic.Tap)
                                    shoot()
                                },
                            )
                            PotPillButton(
                                text = "相册",
                                icon = Icons.Outlined.PhotoLibrary,
                                tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                                onClick = {
                                    haptics(Haptic.Tap)
                                    gallery.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        }
                    }
                } else {
                    CircularProgressIndicator(Modifier.size(28.dp), color = colors.brand, strokeWidth = 2.dp)
                }
            }

            if (preview != null || storedPreview != null) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PotPillButton(
                        text = "重拍",
                        icon = Icons.Outlined.CameraAlt,
                        tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                        onClick = {
                            haptics(Haptic.Tap)
                            shoot()
                        },
                    )
                    PotPillButton(
                        text = "换一张",
                        icon = Icons.Outlined.PhotoLibrary,
                        tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                        onClick = {
                            haptics(Haptic.Tap)
                            gallery.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    )
                    PotPillButton(
                        text = "重新生成",
                        icon = Icons.Outlined.Refresh,
                        tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                        enabled = !busy && original != null,
                        onClick = {
                            haptics(Haptic.Tap)
                            original?.let { renderCard(it) }
                        },
                    )
                }
                Text(
                    "白边粗细和抠图力度在「设置 → 物品」里调，改完点「重新生成」。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = colors.danger)
            }
            hint?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = colors.ink3, lineHeight = 16.sp)
            }

            Spacer(Modifier.height(14.dp))
            ItemField("名称", name, "比如 MacBook Pro") { name = it }
            Spacer(Modifier.height(10.dp))

            Text("类型", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ItemMath.kinds.forEach { (key, label) ->
                    Chip(label = label, active = kind == key, onClick = { kind = key })
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ItemField(
                    label = "买入价",
                    value = priceText,
                    placeholder = "0.00",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { priceText = it }
                ItemTapField(
                    label = "购入日期",
                    value = boughtAt.ifEmpty { "选一下" },
                    modifier = Modifier.weight(1f),
                ) { pickingDate = true }
            }

            Spacer(Modifier.height(10.dp))
            Text("状态", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ItemMath.statuses.forEach { (key, label) ->
                    Chip(label = label, active = status == key, onClick = { status = key })
                }
            }

            if (status == ItemStatus.IN_USE || status == ItemStatus.IDLE) {
                Spacer(Modifier.height(10.dp))
                ItemField(
                    label = "用过几次（可不填，按次摊成本用）",
                    value = usesText,
                    placeholder = "0",
                    numeric = true,
                ) { usesText = it.filter { ch -> ch.isDigit() } }
            }

            Spacer(Modifier.height(10.dp))
            ItemField("备注", note, "在哪买的、什么配置、以后想卖给谁") { note = it }
            Spacer(Modifier.height(4.dp))
        }

        SheetActions(
            confirmText = if (item == null) "收进来" else "保存",
            enabled = name.isNotBlank() && !busy,
            danger = false,
            onConfirm = {
                val price = Fmt.parseYuan(priceText) ?: 0
                val draft = Item(
                    id = itemId,
                    name = name.trim(),
                    kind = kind,
                    price = price,
                    boughtAt = if (status == ItemStatus.WISH) "" else boughtAt,
                    status = status,
                    note = note.trim(),
                    photo = photoName,
                    cutout = cutoutName,
                    uses = usesText.toIntOrNull() ?: 0,
                    retiredAt = if (status == ItemStatus.RETIRED) Fmt.today() else item?.retiredAt.orEmpty(),
                    createdAt = item?.createdAt?.ifEmpty { Fmt.stamp() } ?: Fmt.stamp(),
                )
                if (item == null) vm.createItem(draft) else vm.updateItem(draft)
                saved = true
                haptics(Haptic.Confirm)
                onDismiss()
            },
            onCancel = { close() },
        )
    }

    if (pickingDate) {
        DatePickerSheet(
            value = boughtAt,
            onDismiss = { pickingDate = false },
            onPick = {
                boughtAt = it
                pickingDate = false
            },
        )
    }

    if (confirmingDelete && item != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("删掉「${item.name}」？") },
            text = { Text("物品记录和那两张图都会一起删掉，删了就找不回来。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteItem(item.id)
                    confirmingDelete = false
                    haptics(Haptic.Confirm)
                    onDismiss()
                }) { Text("删除", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text("算了") }
            },
        )
    }
}

/** 详情：大图 + 那几个数 + 加一次使用 */
@Composable
fun ItemDetailSheet(
    vm: PotViewModel,
    item: Item,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, item.cutout, item.photo) {
        value = withContext(Dispatchers.IO) {
            (ItemFiles.load(context, item.cutout.ifEmpty { item.photo }) ?: ItemFiles.load(context, item.photo))
                ?.asImageBitmap()
        }
    }
    val days = ItemMath.daysOwned(item)
    val daily = ItemMath.dailyCost(item)
    val perUse = ItemMath.costPerUse(item)

    PotSheet(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.name, style = MaterialTheme.typography.titleLarge, color = colors.ink, modifier = Modifier.weight(1f))
            ItemStatusBadge(item.status)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            listOf(
                ItemMath.kindLabel(item.kind),
                if (item.boughtAt.isNotEmpty()) "买入 ${item.boughtAt}" else "没记日期",
            ).joinToString("  ·  "),
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.panel2),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = image
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(14.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text("还没拍照片", style = MaterialTheme.typography.bodySmall, color = colors.ink3)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            DetailStat("买入价", Fmt.yuan(item.price), Modifier.weight(1f))
            DetailStat("持有", if (days > 0) "$days 天" else "—", Modifier.weight(1f))
            DetailStat(
                "每天",
                if (item.status == ItemStatus.WISH) "—" else "${Fmt.yuan(daily)}/天",
                Modifier.weight(1f),
                highlight = true,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            DetailStat("用了", if (item.uses > 0) "${item.uses} 次" else "—", Modifier.weight(1f))
            DetailStat("每次", if (perUse > 0) Fmt.yuan(perUse) else "—", Modifier.weight(1f))
            DetailStat("状态", ItemMath.statusLabel(item.status), Modifier.weight(1f))
        }
        if (item.note.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                item.note,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink2,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PotPillButton(
                text = "用了一次",
                icon = Icons.Outlined.Add,
                modifier = Modifier.weight(1f),
                fullWidth = true,
                onClick = {
                    haptics(Haptic.Tap)
                    vm.bumpItemUse(item.id)
                },
            )
            PotPillButton(
                text = "编辑",
                icon = Icons.Outlined.Edit,
                tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                modifier = Modifier.weight(1f),
                fullWidth = true,
                onClick = {
                    haptics(Haptic.Tap)
                    editing = true
                },
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (editing) {
        ItemEditorSheet(
            vm = vm,
            item = item,
            onDismiss = {
                editing = false
                onEdit()
            },
        )
    }
}

@Composable
private fun DetailStat(label: String, value: String, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = MoneyStyle.copy(fontSize = if (highlight) 17.sp else 15.sp),
            color = if (highlight) colors.brand else colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ItemField(
    label: String,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    onChange: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        TextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder, color = colors.ink3, fontSize = 14.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyMedium,
            keyboardOptions = if (numeric) {
                KeyboardOptions(keyboardType = KeyboardType.Decimal)
            } else {
                KeyboardOptions.Default
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.panel2,
                unfocusedContainerColor = colors.panel2,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = colors.brand,
            ),
        )
    }
}

@Composable
private fun ItemTapField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.panel2)
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            Text(value, fontSize = 14.sp, color = colors.ink, maxLines = 1)
        }
    }
}
