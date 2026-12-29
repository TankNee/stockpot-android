# Stockpot Mobile

**一本放在手机里的私人账本 —— 本地优先、可自建同步、长在 Jetpack Compose 上的记账与资产管理 App。**

[简体中文](README.md) · [English](README_EN.md) · [产品主页 Landing Page](https://stockpot.neeto.cn/)

![Stockpot Mobile 浅色界面](docs/shots/hero.jpg)

![version](https://img.shields.io/badge/version-0.19.57-111111) ![platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white) ![kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white) ![compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white) ![local-first](https://img.shields.io/badge/local--first-SQLite-D9714E)

Stockpot Mobile 是桌面记账软件 [Stockpot](../stockpot) 的 Android 客户端。它不要求你注册账号：账本存在应用私有目录的 SQLite 数据库里，不登录就永远不出这台手机；登录只是**可选项**——登录之后整份账本同步到你自己（或默认的）服务器（[stockpot-server](../stockpot-server)）。行情和汇率是只读的公共接口，同样不需要账号。

- **不联网也能记** — 记账、搜索、统计、导入、资产与持仓计算全部在本机完成。
- **账本属于你** — SQLite 单库 + 可导出的 `ledger.json`，与桌面端双向互通。
- **一张表单搞定所有账** — 支出、收入、转账共用一个「记一笔」页；退款关联、分类树、账户、项目、时间都在同一个页面上。
- **能聊账本的 AI** — 底栏自带 AI 助手，接任意 OpenAI 兼容接口，工具调用直接翻账本、算净资产、看持仓。
- **自己的更新通道** — 不走应用商店，稳定版 / 尝鲜版双通道，应用内直接下载校验安装。

## 界面预览

### 浅色

<table>
  <tr>
    <td align="center"><img src="docs/shots/overview-light.jpg" width="250"/><br/><b>总览</b><br/><sub>本月支出、每日柱图、分类环形与排行</sub></td>
    <td align="center"><img src="docs/shots/entries-light.jpg" width="250"/><br/><b>流水</b><br/><sub>按日分组的账目卡片，无方框图标</sub></td>
    <td align="center"><img src="docs/shots/editor-light.jpg" width="250"/><br/><b>记一笔</b><br/><sub>大号金额、分类格、快捷条与自带键盘</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/shots/assets-light.jpg" width="250"/><br/><b>资产</b><br/><sub>3D 滚筒净资产与资产构成色带</sub></td>
    <td align="center"><img src="docs/shots/accounts-light.jpg" width="250"/><br/><b>资产 · 账户</b><br/><sub>按类型分组，信用卡显示下月待还</sub></td>
    <td align="center"><img src="docs/shots/overview-calendar-light.jpg" width="250"/><br/><b>总览 · 日历</b><br/><sub>格子按当日花销着色，最近记录与项目入口</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/shots/appearance-light.jpg" width="250"/><br/><b>外观与色板</b><br/><sub>Porcelain Deck 色板、字样与记账约定预览</sub></td>
    <td align="center"><img src="docs/shots/settings-light.jpg" width="250"/><br/><b>设置</b><br/><sub>浅色/深色/跟随系统与各自定义入口</sub></td>
    <td align="center"><img src="docs/shots/items-light.jpg" width="250"/><br/><b>物品栏 · 空状态</b><br/><sub>拍照登记物品，看每天摊下来多少钱</sub></td>
  </tr>
</table>

### 深色

![Stockpot Mobile 深色界面](docs/shots/hero-dark.jpg)

<table>
  <tr>
    <td align="center"><img src="docs/shots/entries-dark.jpg" width="250"/><br/><b>流水 · 深色</b></td>
    <td align="center"><img src="docs/shots/appearance-dark.jpg" width="250"/><br/><b>外观与色板 · 深色</b></td>
    <td align="center"><img src="docs/shots/items-dark.jpg" width="250"/><br/><b>物品栏 · 深色空状态</b></td>
  </tr>
</table>

## 设计语言：Porcelain Deck

整套界面取自 **Porcelain Deck** 设计系统（完整规范见 [DESIGN.md](DESIGN.md)）：一块暖瓷色的桌面，上面只放两种东西——**白色发丝线瓷卡**，和**一块安静的内容片**。墨黑只用来写字和做那唯一一颗实心按钮，陶土色只做焦点；其他全是暖灰。

- **单一 Token 文件** — 颜色、圆角、间距、字阶、投影全部集中在 [`PorcelainTokens.kt`](app/src/main/java/cn/neeto/stockpot/ui/theme/PorcelainTokens.kt)，`Theme.kt` 从它派生 Material 主题，界面里不再散落魔法值。
- **浅 / 深双色板** — 同一套语义色名，两套取值；外观页可以把色板和字样直接预览出来。
- **卡片** — 26dp 圆角、0.5dp 发丝线描边、5dp 极淡投影，统一由 `Modifier.potCard()` 提供，深浅色各自取自己的投影色。
- **按钮** — 主按钮是 52dp 高的墨黑实心胶囊，次按钮是白底描边胶囊；底栏是一枚悬浮白胶囊，选中的 tab 坐在暖瓷凹井里，右侧是圆形加号（上下文决定是「记一笔」还是「添加账户」）。
- **字体** — 标题、正文、控件统一用系统无衬线，层级只靠字号与字重区分；所有金额使用 Barlow 窄体数字，等宽排布不跳动，放不下时按可用宽度缩字号而不是截断。
- **内容色** — 黄油 / 鼠尾草 / 薄雾三组粉彩小方块只用于分类与物品图标，不再给列表行垫大色块。

| Token | 浅色 | 深色 |
|---|---|---|
| canvas 画布 | `#F7F5F0` | `#161513` |
| panel 卡片 | `#FFFFFF` | `#211F1C` |
| panel2 凹井 | `#EFEDE8` | `#2E2C29` |
| ink / ink2 / ink3 | `#111111` / `#6E6C67` / `#A3A09A` | `#F4F2ED` / `#9D9992` / `#6C6964` |
| hairline 发丝线 | `#DAD7D0` | `#3A3733` |
| brand 实心按钮 | `#111111` | `#F4F2ED` |
| accent 陶土焦点 | `#D9714E` | `#D9714E` |

**动效**（不引入额外依赖，全部是 Compose 原生的 `animate*AsState` / `graphicsLayer` / `Canvas`）：

- **顶栏滚动收起** — 列表实际滚动距离驱动顶栏收起，先过一层临界阻尼弹簧（stiffness 240）再做 smoothstep 映射；放大的标题、说明文字和操作圆钮一起平滑过渡。
- **切 tab 与子页面转场** — 顶栏标题 170ms 淡出淡入；进入子页面时顶栏让位与页面转场共用同一段 240ms 缓动。
- **记一笔展开** — 从来源流水行摊开（折叠 / 缩放 / 侧滑 / 上推四种动画可选），关闭时原路缩回。
- **3D 滚筒余额** — 资产页的净资产用 `DrumBalance` 逐位滚动：每位数字一个 10 面滚筒（面距 80°），`cos^1.6` 透明度、`0.86 + 0.14·cos` 缩放、`sin·radius` 纵移、上下 24% 渐隐，级联延迟 45ms/位，弹簧 damping 0.66 / response 0.58，按最短路径翻转。参数完整移植自 Expo 的 *3D Drum Balance Pop-In*。
- **触感反馈** — 切 tab、加号、chip 选择、分段切换、开关、保存与删除各有轻/重一档震动；滚动、输入、返回不震。

## 功能

底栏五个 tab：**总览 / 流水 / 资产 / AI / 设置**（AI tab 可在设置里隐藏）。进入二级页面（账户、股票、项目、导入、分类管理等）时底栏整体滑下，页面自带返回头。

### 总览

- 月 / 年两个视角：支出、收入、结余、日均、笔数一屏看清。
- 每日支出图（柱状 / 曲线切换）、支出分类环形图与排行、月度日历（格子按当天花销着色，点一天看当天流水）、最近记录。
- 底部是**项目入口**（露最近三个）和**股票入口**，可继续进入项目列表 / 股票总览。
- 左右滑动切换月份（年视角下一次翻一年），下拉刷新会对一次云端并顺手刷新行情。

### 流水

- 按月列出，按日分组并显示当日收支合计；点一行进入编辑，长按弹删除确认（删除后 3.6 秒内可撤销）。
- 顶部只有月份、搜索框和筛选按钮，条件全部收进底部弹层：类型、类目、账户、金额范围、时间范围（跟随月份 / 近 7 天 / 近 30 天 / 本月 / 自定义）、排序（时间或金额，升降序）。
- 生效的筛选条件以可点掉的标签排在列表上方；按金额排序时自动取消按日分组，改为平铺并在右侧用日期代替时间。
- 全额退款的条目原金额带删除线并标注「已全额退款」，不会让当月支出看起来像真的花了那么多。
- 支持左右滑换月、下拉刷新。

### 记一笔 / 编辑账目

- 整页表单：顶部是关闭 / 返回圆钮、支出 / 收入 / 转账分段器和墨黑「保存」胶囊。
- 一级分类横排圆形图标，末尾是搜索圆钮（搜索或新建分类）；子分类以 5 列网格铺在瓷卡上，首格是「整个」，没有图标的分类退回首字。
- 底部白面板：账户 / 项目 / 时间 / 对方 / 退款关联 / 更多六个快捷条，大号金额，低于已退金额时即时提示，快捷金额 ¥10 / 20 / 50 / 100，以及自带数字键盘（右列常驻「清空」与整高黑色「完成」）。
- 「补充信息」弹层里可以改对方、备注、退款关联，查看来源（微信 / 支付宝 / iCost / CSV / 手记）、具体时间、平台交易单号、记录时间等只读元信息，或删除这一笔。
- 退款关联：任何一条账目都能手动关联退款与原始消费，候选按「金额一致 → 日期近」排序，配错可当场解除；全额退款条目的原金额带删除线。
- 打开动画可在设置里换成折叠 / 缩放 / 侧滑 / 上推；「记一笔」从底栏加号长出来，编辑时从那一行摊开。

### 资产与物品

- **资金**页：滚筒净资产、总资产、总负债、按类型的资产构成色带，下面按类型分组列出账户（储蓄卡、现金 / 零钱、信用卡、投资、公积金、医保……以及自定义类型）。
- 添加账户分两步：选类型 → 填名称、备注、余额、币种；「计入总资产」关掉后余额只留在列表里，「记账时可被选择」决定它是否出现在记一笔的账户候选里。
- **信用卡填「下月待还」**：输入正数，落库存负数，资产页显示为负的待还金额并自动从净资产里扣掉；老账本里填成正数的信用卡余额在载入时会被翻过来。
- 导入账单里识别出来、但还没建成账户的名字会单独列出来，点一下就连名字带类型建好。
- **物品**页：把相机、电脑、球鞋这类东西拍照登记（自动抠图成白边贴纸，白边粗细与抠图力度可调），按购买价与购买日计算「每天成本」，也可以按使用次数算「每次成本」；状态分使用中 / 闲置 / 已退役 / 愿望。物品总值默认不计入净资产，可在设置里打开。

### AI 助手

- 底栏点「AI」直接聊天；未配置时引导你去 **设置 → AI → 接口与能力**，填一个 OpenAI 兼容的接口地址、密钥和模型名即可（DeepSeek、Kimi、通义、智谱、自建服务都行），密钥只存本机。
- 它会**调用工具**真的去翻账本：月度体检、花销透视、资产与负债、持仓盈亏都有现成的问题模板；查不到的东西直接说查不到，不编造。
- 支持 Markdown 渲染、思考过程折叠、token 用量与生成速度显示；可以让 AI 提出账目修改，但**必须经你确认**才会写入账本。
- 可选能力：联网搜索（独立搜索服务或 DeepSeek 搜索模型）、MCP 服务器、技能、记忆；支持从相册或文件添加附件；聊天记录可选择同步。
- **丢一份表格让它整理成账单**：从加号选 Excel（`.xlsx`）或 CSV / TSV，AI 只读表头与几行样例摘要（不把整张表塞给模型），整理出列映射后在对话里给一张预览卡（来源、可导入 / 重复 / 忽略、收支合计、日期范围、列映射、几笔样例）；拿不准的字段（哪行是表头、正负号含义、分类对应……）会让底部面板弹出来让你点选，答完接着往下走；点卡片上的「导入 N 笔」才真正写入账本，走的是设置页导入同一套引擎与去重规则。

### 股票

- 总览里的股票卡 → 股票总览（市值、今日盈亏、持仓盈亏）→ 券商账户 → 单只股票详情；可建多个券商账户，每只票记成本价与股数，A 股 / 港股 / 美股都支持。
- 券商账户卡片带近一个月市值曲线与区间涨跌；账户页的收益走势卡可在 1 个月 / 3 个月 / 1 年之间切换市值、盈亏、收益率三条曲线，手指拖动查看某一天。
- 个股详情提供当日分时与最近 90 根前复权日 K（涨红跌绿，叠 MA5 / MA20），拖动查看每一根的开高低收。
- 行情来自腾讯公开接口（`qt.gtimg.cn` / `web.ifzq.gtimg.cn`，不需要 key）；拉不到就按成本价计算，不编造价格和曲线。股票市值计入资产页净资产，作为独立分组计入资产构成。

### 项目

- 项目只是分组：给一段时间的账目（出差、旅行、装修）起个名字，不影响分类和金额；删除项目只解除分组，一条账都不会删。
- 项目详情里可以批量添加账目。

### 导入账单

- 支持微信 `.xlsx`、支付宝 `.csv`、iCost `.xlsx` / `.csv`、通用 CSV、桌面端 `ledger.json`。
- 其他软件导出的表也可以交给 **AI 助手**整理：在对话里附上 `.xlsx` / `.csv` / `.tsv`，确认预览卡后导入，来源记为「AI 整理」。
- 导入前先预览（新增 / 重复 / 忽略、收支合计、日期范围、样例行），确认后才写入；在微信 / 支付宝里直接「分享到 Stockpot」也会落到导入页。
- 详细解析规则见下表。

### 设置

- **外观与色板**：浅色 / 深色 / 跟随系统，直接预览色板与字样。
- **更新通道**：正式版 / 尝鲜版。
- **打开条目的动画**：折叠 / 缩放 / 侧滑 / 上推。
- **图标样式与圆形遮罩**。
- **AI**（接口、模型、搜索、MCP、技能、记忆、底栏显示）、**物品**（白边、抠图、成本口径）。
- **分类管理**、**关键词规则**、**退款配对**（待配对 / 还能退 / 已配对，带核查卡）、**条目标题整理**（把「美团」换成备注里的菜名）。
- **数据管理**（导入、导出 / 导入账本、载入示例、清空流水）、**账号**（登录与同步）、**导出诊断日志**、**关于与检查更新**。

### 云端同步（可选）

不登录时这一整套都不存在：没有账号，没有网络请求，账本只在本机。登录入口在 **设置 → 账号**。

- **同步什么**：整份账本（账目、分类、规则、钱包、项目、股票池、券商账户、物品），直接推 `ledger.json` 文档而不是逐条 diff。
- **什么时候同步**：改完停手 4 秒推一次；回到前台对一次账；点「立即同步」马上来一次。没网就安静失败，记账不受影响。
- **并发请求合并**：开机 bootstrap、回前台、防抖、下拉刷新同时到达时只有一份真的在跑，其余等同一份结果（`SingleFlight`），整轮在 IO 线程执行。
- **删除不回弹**：每次本地改动都会对比前后账本，消失的记录写成墓碑（`sync-state.json`）随快照上传，另一台设备据此清理。
- **冲突处理**：条目取并集；冲突条目看本机自上次同步后有没有动过，没动过以云端为准，动过以本机为准。
- **服务器是自己的**：默认 `https://api.stockpot.neeto.cn`，登录页可改成任意自建地址，打包时可用 `STOCKPOT_SERVER` 覆盖。退出登录只清令牌，本机账本一个字都不动。
- **换手机**：装好应用 → 设置 → 登录同一账号 → 云端那份合进来，接着记。

### 应用内更新与双通道

- 每次启动静默查一次更新；**设置 → 关于**里可手动检查。有新版本才展开说明、大小和 versionCode。
- 下载走 OkHttp 流式写文件并边写边算 SHA-256，校验不过允许安装；安装通过 `FileProvider` 把 `updates/` 里的 APK 交给系统安装器。
- **正式版（stable）/ 尝鲜版（beta）双通道**：客户端检查更新时带上 `channel=beta`（仅尝鲜通道），服务端 `GET /api/v1/app/latest` 按渠道返回各自线路上的最新版本；老客户端不带 `channel` 只会拿到正式版。
- 尝鲜版可以更快收到新界面预览，随时在设置里切回正式版。

### 监控与埋点

给自家的管理台「监控」页签供数：**不接任何第三方统计服务**，埋点直接发到同步服务器（默认 `https://api.stockpot.neeto.cn/api/v1/telemetry/mixpanel`，在设置里换了服务器就跟着走）。

- **SDK**：Mixpanel Android SDK `8.14.0`（Apache-2.0），只当传输与队列层用——`serverURL` 指到自家的 `/api/v1/telemetry` 收口，关掉自动事件、特性开关和 SDK 自带的崩溃处理器（崩溃仍由 `Diag` 抓）。
- **上报内容**：`tab_click`（含原地重复点击）、`page_view` / `page_dwell` / `page_render`（浏览、停留时长、首帧）、`app_launch`（冷启动到首帧、Application 到首帧）、`sync_result`（每轮账本同步的结果与耗时）、`api_metrics`（按 60 秒窗口聚合：接口、host、方法、路径、调用量、失败量、网络错误、平均 / P95 / 最大耗时、QPS）。覆盖同步、行情（`HttpURLConnection`）、AI / MCP / 联网工具 / 抠图等所有网络出口。不带任何账目文本或账号内容。
- **不卡界面**：界面和请求线程上只做「改内存状态 + 往单线程队列丢一条 / 接口聚合器记一笔」，Mixpanel 初始化、JSON、落盘、批量上报全在 `stockpot-telemetry` 后台线程（低优先级守护线程）；退后台时立刻把当前页停留和接口汇总发出去。

### 图标

![图标](docs/icons.png)

图形是**齿口票根 + 上扬折线**：票根指向账单，折线加端点的数据点是股票。

自适应图标只露中间 72dp，所以图形按 108dp 画布设计、主体控制在中心半径 33 的圆里。设置里能换四种样式（朱砂 `#E1543A` 默认 / 墨 `#1C1A17` / 米白 `#F2E9DA` / 松绿 `#1F6B57`），另有一个「圆形遮罩」开关；实现上每种样式对应一个 `activity-alias`，切换时先开新的再关旧的，带 `DONT_KILL_APP`。

## 支持的账单

| 来源 | 格式 | 说明 |
|---|---|---|
| 微信支付 | `.xlsx` | 按表头 `交易时间 / 交易对方 / 商品 / 收/支 / 金额(元)` 识别，自动跳过前几行说明 |
| 支付宝 | `.csv`（通常 GBK） | 两代表头都认；`付款时间` 优先于 `交易创建时间` |
| iCost | `.xlsx` / `.csv` | 保留 `一级分类 / 二级分类` 两级分类 |
| 通用 CSV | `.csv` | 日期 + 金额即可；支持 `支出金额` / `收入金额` 分列，银行流水也能进 |
| Stockpot 账本 | `.json` | 按 id + 去重键合并，重复导入不产生重复账目 |
| AI 整理 | `.xlsx` / `.csv` / `.tsv` | 列映射由 AI 给出、你点预览卡确认；符号含义拿不准时会先弹选项问你 |

解析规则（与桌面端一致）：

- **按列名找列，不看位置**；扩展名不作数，靠文件字节判断是不是 zip。
- 微信的 Excel 日期序列号（如 `46348.4575`）会换算成 `2026-11-22 10:58`；支付宝 GBK 用 GB18030 解码（UTF-8 先试，失败再退回）。
- `交易关闭 / 失败 / 已撤销 / 已取消` 的行丢弃，`退款` 行保留。
- 微信改写原消费行状态（`已全额退款`）的直接记在原行；支付宝的独立退款行按「同平台、45 天内、剩余未退金额分毫不差、商户和账户都对得上、且唯一」匹配原消费，退款行本身也保留（标为不计入合计），两条通过 `refundLinkId` 互相指向、可互跳。没配上的退款行留着手动关联，绝不按「金额差不多」硬凑。
- `/` 与 `不计收支` 视为账户互转，可见但不计入收支；余额宝 / 零钱通的「收益发放」算收入。
- 去重键优先用交易单号，没有则用 `来源:日期:时间:金额:对方`；旧版本没有时间的行按 `来源:日期:金额:对方` 兜底。
- 分类依次看：关键词规则（最长命中胜出）→ 平台自己的分类标签 → 猜测 → 归入「其他」。

## 数据

```jsonc
{
  "entries": [
    {
      "id": "…", "date": "2026-11-22", "time": "12:20",
      "kind": "expense", "amount": 1850, "category": "餐饮/午餐",
      "account": "微信零钱", "counterparty": "楼下小馆", "note": "",
      "source": "wechat", "externalId": "4200001…",
      "excluded": false, "archived": false,
      "refundedAmount": 0, "refundedAt": "",
      "categoryLocked": false, "projectId": "", "createdAt": "2026-11-22T04:20:11Z"
    }
  ],
  "categories": [{ "name": "午餐", "parent": "餐饮", "kind": "expense", "icon": "food" }],
  "accounts": ["微信零钱"],
  "wallets": [{ "id": "…", "name": "招商银行", "kind": "debit", "balance": 4286500 }],
  "projects": [{ "id": "…", "name": "杭州出差", "startDate": "2026-11-12", "endDate": "2026-11-14" }],
  "rules": [{ "id": "seed-0", "pattern": "星巴克", "category": "餐饮/咖啡" }],
  "schemaVersion": 4
}
```

- 金额一律以**分**（`Long`）存储，汇总不会漂移；支出用红、收入用绿（国内习惯）。
- 字段名与桌面端 `ledger.json` 完全一致（camelCase）；老版本 `categories` 为纯字符串数组也能读。
- 落盘：`databases/ledger.db`（SQLite）。一次编辑只写动过的行：账目按 id 比对新旧快照，只 upsert 改过的、只删真没了的；分类 / 规则等有序小表顺序变了就整表重写。编辑后 180ms 防抖落库，切后台立刻 flush。
- 从 0.16 及更早版本升级时，首次启动把 `filesDir/ledger.json` 读进库并把原文件改名成 `ledger.imported.json` 留档。
- 读库放在 IO 线程，界面分「还没读完 / 真的空 / 有数据」三态（`LedgerPhase`），冷启动不会误闪「账本还是空的」。

## 技术栈与结构

Kotlin 2.1 · Jetpack Compose（BOM 2024.12）· Material 3 · kotlinx.serialization · OkHttp · SQLite · Mixpanel Android SDK（埋点）· minSdk 26 / targetSdk 35。没有 DI 框架、没有导航库、没有 ORM——单 Activity + 一个状态源，启动快、依赖少。

```
app/src/main/java/cn/neeto/stockpot/
  PotApp.kt                  Application：持有 store 与 settings
  MainActivity.kt            单 Activity，处理系统分享进来的文件
  core/model/Ledger.kt       账本模型、默认分类树与规则、老格式兼容
  core/data/                 汇总统计、编辑纯函数、SQLite 增量落盘、三态加载
  core/importer/             xlsx / csv 读取，微信 / 支付宝 / iCost / 通用 CSV 解析与导入合并
  core/item/                 物品成本计算、抠图与文件管理
  core/ai/                   LLM 客户端、工具调用、账本 / 物品 / 计算 / 联网 / MCP / 记忆 / 技能
  core/net/                  同步、SingleFlight、更新检查与下载、安装包校验
  core/telemetry/            埋点总入口（Mixpanel）、接口聚合器、页面停留/首帧计时
  core/settings/             主题、动画、图标、更新通道等偏好
  ui/theme/PorcelainTokens.kt  Porcelain Deck 设计 Token（唯一来源）
  ui/theme/Theme.kt          由 Token 派生的 Material 主题与排版
  ui/PotRoot.kt              五个 tab 的路由、叠加页层级与转场、底栏与顶栏
  ui/PotViewModel.kt         状态与所有写操作
  ui/components/             卡片、胶囊按钮、分段控件、DrumBalance、图表、日历、流水行、Markdown …
  ui/screens/                总览 / 流水 / 资产 / 物品 / AI / 设置 / 账号 / 分类 / 规则 / 项目 / 股票 / 导入 / 记一笔 …
app/src/test/java/…          259 条单元测试 + 45 个账本压测场景
docs/shots/                  README 截图
DESIGN.md                    Porcelain Deck 设计规范
```

## 构建与测试

```bash
./gradlew :app:assembleRelease    # 已签名、经 R8 压缩的 release APK
./gradlew :app:assembleDebug      # 调试包，包名带 .debug，与正式包可共存
./gradlew :app:testDebugUnitTest  # 243 条单元测试
./gradlew :app:perfTest           # 45 个账本压测场景（1k / 20k / 50k 条）
./gradlew :app:coverageReport -PcoverageHtml=true  # 覆盖率报告
```

- **单测**覆盖解析、去重、退款、汇总、分类改名、JSON 兼容、日期换算、金额格式、筛选、标题交换、股票搜索、同步协议与并发、安装包校验、滚筒数字最短路径、冷启动三态等（共 22 个测试类）。
- **压测**独立成任务，不挡单测；每档账本跑 15 个高频纯逻辑场景，同时卡**预算**（本机中位数 × 6）与**线性度**（50k 相对 1k 不超过 150 倍），报告在 `app/build/reports/perf/ledger-perf.md`。
- **CI**（`.github/workflows/ci.yml`）：每次推送和 PR 并行跑单测、覆盖率、压测，结果写入 Job Summary 并上传 Artifact。

签名配置在 `keystore.properties`，key 在 `keystore/stockpot-release.jks`（密码 `stockpot2026`，alias `stockpot`）——同一个 key 才能覆盖安装，换 key 会导致已装用户必须卸载重装。`proguard-rules.pro` 保留了 kotlinx.serialization 的 `$$serializer` 与模型字段名，避免混淆 `ledger.json` 的 key。

## 发布流程

发版不走应用商店，全部由 Git tag 触发 GitHub Actions（`.github/workflows/release.yml`）：

1. 在 `app/build.gradle.kts` 同步升 `versionCode`（+1）与 `versionName`，提交并 push。
2. 打 tag `vX.Y.Z` 并 push（tag 必须与 `versionName` 完全一致，CI 会校验）。
3. CI 从 Secrets 还原签名 key，编译 release APK，先生成 GitHub Release，再把包投递到更新服务器的 deploy 接口。
4. **渠道由 tag 所在分支决定**：tag 只落在 `ui-refactor` 上是 **beta（尝鲜版）**；合入 `master` 或直接打在 `master` 上是 **stable（正式版）**，GitHub Release 同步标记 prerelease。

移动端当前建议的日常节奏：在 `ui-refactor` 上迭代并发 beta，界面稳定后合入 `master` 升版发 stable。

## 相关项目

- [stockpot](../stockpot) — 桌面端（账本格式与口径的源头）
- [stockpot-server](../stockpot-server) — 同步与更新服务端（Express + SQLite）
- [DESIGN.md](DESIGN.md) — Porcelain Deck 设计规范
