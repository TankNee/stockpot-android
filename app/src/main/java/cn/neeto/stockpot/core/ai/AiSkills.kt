package cn.neeto.stockpot.core.ai

/**
 * 技能 = 一段「怎么把某件事做好」的操作手册。
 *
 * 不预先把所有手册都塞进系统提示：那样每次提问都要驮着几千字，模型还容易被不相干的步骤带偏。
 * 只给它一行目录（名字 + 一句话），它觉得对得上，再调 `load_skill` 把正文取过去照着做。
 * 这就是 skills 的要义——**按需加载的上下文**，不是插件。
 */
data class AiSkill(
    val id: String,
    val name: String,
    val desc: String,
    /** 界面上的小图标，一个字符就够 */
    val emoji: String,
    val body: String,
)

object AiSkills {

    val all: List<AiSkill> = listOf(
        AiSkill(
            id = "monthly_review",
            name = "月度体检",
            desc = "这个月花得怎么样、跟上月比哪里变了",
            emoji = "📊",
            body = """
                用户想看月度体检时，按这个顺序做：
                1. summarize_month 取本月；再取上一个月，两个数字并排放。
                2. 差额超过 15% 的分类，逐个用 search_entries 翻出最大的几笔，找出「是哪几笔把它顶上去的」。
                3. 结论要具体到商户和金额，不要说「餐饮支出偏高」这种空话，要说「外卖比上月多 620，主要是 11 号之后连着四天点的同一家店」。
                4. 最后给一条能落地的建议，只给一条。用户不需要五条正确但没人会做的建议。
                输出格式：先一句话总览（花了多少、比上月多/少多少），再列三条最值得说的变化，最后一条建议。
            """.trimIndent(),
        ),
        AiSkill(
            id = "spending_xray",
            name = "花销透视",
            desc = "按分类、商户、时间段拆开看钱去哪了",
            emoji = "🔍",
            body = """
                用户想弄清钱花去哪了：
                1. summarize_month 拿到分类占比，先指出占比最大的三类。
                2. 对最大的那一类用 search_entries（带 category 和 month，limit 60）把明细拉出来，按商户在心里归堆。
                3. 回答用「分类 → 商户 → 金额 → 笔数」的顺序，让用户能从粗到细看下来。
                4. 如果发现同一商户当月出现 8 次以上，明确指出「这是订阅/习惯性消费」。
                注意：退款已经抵在原消费上（effectiveAmount 是净额），不要重复计入，也不要把它当支出再算一遍。
            """.trimIndent(),
        ),
        AiSkill(
            id = "investment_review",
            name = "投资复盘",
            desc = "持仓盈亏、集中度、现金比例",
            emoji = "📈",
            body = """
                用户要看投资情况：
                1. stock_portfolio 拿到总市值、成本、浮盈和每个账户的明细。
                2. 算三个比例：单一持仓占总市值多少、券商现金占总资产多少、浮盈占总成本多少。
                3. 判断要点：单只超过 35% 提醒集中度；现金低于 5% 提醒没有加仓余量；浮亏超过 15% 的票单独点出来。
                4. 明确告诉用户「行情是最近一次拉取的，不一定是最新价」，盈亏按这个口径说。
                不要说「注意风险」「长期看好」这类谁都会说的话，只说数字说明了什么。
            """.trimIndent(),
        ),
        AiSkill(
            id = "refund_audit",
            name = "退款核对",
            desc = "有没有退款没跟原消费对上",
            emoji = "↩️",
            body = """
                用户怀疑有退款没对上账：
                1. refund_pending 先看待配对和已配对的数量。
                2. 对每一笔待配对退款，用 search_entries 在退款日期前 45 天内找金额相近的支出，把候选摆出来让人自己判断。
                3. 明确指出「哪一笔最可能是原消费，为什么」，但不要下结论说一定对上了——配对是用户点一下的事。
                4. 如果待配对为 0，就直接说没有需要处理的，别硬找。
            """.trimIndent(),
        ),
        AiSkill(
            id = "saving_plan",
            name = "存钱计划",
            desc = "按现在的收支定一个能坚持的存钱目标",
            emoji = "🎯",
            body = """
                用户想存钱：
                1. 用 summarize_month 连看三个月（有几个月看几个月），算出平均月结余。
                2. 目标定在「平均结余的 70%」——按 100% 定必然失败，这是计划，不是许愿。
                3. 指出最该砍的一类支出，给出具体金额（比如「外卖砍一半，每月省 620」）。
                4. 用 net_worth 看现在的净资产，算出按这个速度多久能达到用户提的目标（用户没提就别说多久）。
                输出要像一个能执行的计划：每月存多少、从哪来、第一个月先做什么。
            """.trimIndent(),
        ),
        AiSkill(
            id = "project_review",
            name = "项目复盘",
            desc = "某次旅行/装修/搬家一共花了多少、花在哪",
            emoji = "🧾",
            body = """
                用户问某个项目的花销：
                1. list_projects 先拿项目清单——**它已经带支出合计和笔数**，名字对不上就把清单摆给他挑。
                2. project_detail 拿分类、按月、按账户的构成，把最大的两三类点出来。
                3. 要看具体哪几笔，search_entries 带 project 参数（limit 60），按商户归堆。
                4. 最后补一句「另外还有 N 笔没归到任何项目」，问要不要一起归进来（归组用 assign_project）。
                金额都是有的，不要说「只能看到笔数」；也不要自己把日期区间和别的账硬凑一起算——那样会把日常开销算进来。
            """.trimIndent(),
        ),
        AiSkill(
            id = "account_audit",
            name = "账户体检",
            desc = "资产分布是否合理、有没有僵尸账户",
            emoji = "🏦",
            body = """
                用户想看看账户情况：
                1. net_worth 拿资产、负债、按类型的构成；list_accounts 拿逐个账户。
                2. 几个判断：活期占比过高（超过总资产 40%）说明钱躺着没收益；信用卡欠款占月支出比例过高要提醒；
                   余额长期不变（history 里几个月没动）的账户点出来，问用户是不是该关掉。
                3. 负债部分单独说清楚：欠了多少、几张卡、有没有免息期快到的。
            """.trimIndent(),
        ),
    )

    fun byId(id: String): AiSkill? = all.firstOrNull { it.id == id }

    /** 新装的默认开哪几个：不要全开，目录太长模型反而挑不准 */
    val defaultEnabled: Set<String> = setOf(
        "monthly_review",
        "spending_xray",
        "investment_review",
        "project_review",
    )

    /** 系统提示里的目录，一行一个 */
    fun catalog(enabled: Set<String>): String =
        all.filter { it.id in enabled }
            .joinToString("\n") { "- ${it.id}：${it.name} —— ${it.desc}" }
}
