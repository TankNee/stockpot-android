package cn.neeto.stockpot.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Porcelain Deck 设计 Token —— 全应用唯一的样式来源。
 *
 * 严格对应仓库根目录的 DESIGN.md（https://stringers.io/styles/cards/porcelain-deck）：
 * 暖瓷画布、白色发丝线卡片、衬线提问 + 无衬线解释、陶土色只做「此刻」标记、
 * 胶囊按钮只有一描边一实黑两种。界面里不要再写死颜色 / 圆角 / 字号，一律从这里取。
 */
object PorcelainDeck {

    /** 一套完整的语义色。light / dark 两份，结构相同。 */
    data class Palette(
        val canvas: Color,
        val surface: Color,
        val bubble: Color,
        val well: Color,
        val hairline: Color,
        val hairlineSoft: Color,
        val ink: Color,
        val text: Color,
        val secondary: Color,
        val tertiary: Color,
        val accent: Color,
        val chipButter: Color,
        val chipButterInk: Color,
        val chipSage: Color,
        val chipSageInk: Color,
        val chipMist: Color,
        val chipMistInk: Color,
        /** 卡片投影颜色：浅色几乎看不见，只留一点点「浮起」的错觉。 */
        val cardShadow: Color,
        val barShadow: Color,
    ) {
        /** 三组内容色：分类、标签循环使用。 */
        val chips: List<Pair<Color, Color>> get() = listOf(
            chipButter to chipButterInk,
            chipSage to chipSageInk,
            chipMist to chipMistInk,
        )
    }

    val Light = Palette(
        canvas = Color(0xFFF7F5F0),
        surface = Color(0xFFFFFFFF),
        bubble = Color(0xFFECEAE5),
        well = Color(0xFFEFEDE8),
        hairline = Color(0xFFDAD7D0),
        hairlineSoft = Color(0xFFE6E3DD),
        ink = Color(0xFF111111),
        text = Color(0xFF2B2A27),
        secondary = Color(0xFF6E6C67),
        tertiary = Color(0xFFA3A09A),
        accent = Color(0xFFD9714E),
        chipButter = Color(0xFFF6E1A8),
        chipButterInk = Color(0xFF7A5A12),
        chipSage = Color(0xFFDCE5D4),
        chipSageInk = Color(0xFF3F5A38),
        chipMist = Color(0xFFE1E2EC),
        chipMistInk = Color(0xFF454A6B),
        cardShadow = Color(0x0A000000),
        barShadow = Color(0x0F000000),
    )

    val Dark = Palette(
        canvas = Color(0xFF161513),
        surface = Color(0xFF211F1C),
        bubble = Color(0xFF2B2926),
        well = Color(0xFF2E2C29),
        hairline = Color(0xFF3A3733),
        hairlineSoft = Color(0xFF302D2A),
        ink = Color(0xFFF4F2ED),
        text = Color(0xFFE2DFD8),
        secondary = Color(0xFF9D9992),
        tertiary = Color(0xFF6C6964),
        accent = Color(0xFFD9714E),
        chipButter = Color(0xFF4A3E1E),
        chipButterInk = Color(0xFFF1D58A),
        chipSage = Color(0xFF2F3A2B),
        chipSageInk = Color(0xFFBFD3B5),
        chipMist = Color(0xFF2E3040),
        chipMistInk = Color(0xFFC5C8E0),
        cardShadow = Color(0x33000000),
        barShadow = Color(0x4D000000),
    )

    fun palette(dark: Boolean): Palette = if (dark) Dark else Light

    /** 间距节奏：全站 4 的倍数。 */
    object Space {
        val screenMargin = 20.dp
        val cardPadding = 22.dp
        val cardGap = 14.dp
        val deckOffset = 9.dp
        val deckInset = 14.dp
        val sectionGap = 30.dp
        val bubbleH = 18.dp
        val bubbleV = 16.dp
        val listBottomInset = 110.dp
    }

    /** 圆角。 */
    object Radius {
        val chip = 5.dp
        val bubble = 22.dp
        val card = 26.dp
        val field = 12.dp
        val tag = 22.dp
    }

    /** 关键尺寸。 */
    object Size {
        val pillHeight = 52.dp
        val tabHeight = 64.dp
        val navCircle = 44.dp
        val avatar = 56.dp
        val hairline = 0.5.dp
    }

    /** 衬线：提问、标题、大数字。Android 用系统 Serif（中文落到宋体一系）。 */
    val Serif: FontFamily = FontFamily.Serif

    /** 无衬线：解释、数据、控件。 */
    val Sans: FontFamily = FontFamily.SansSerif

    // ---------------- 字阶（对应 DESIGN.md typography） ----------------

    /** 屏幕标题 / 问候，最多两行。 */
    val Display = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 36.sp,
        lineHeight = 39.sp,
        letterSpacing = (-0.9).sp,
    )

    /** 统计数字（衬线、比例数字，不用等宽）。 */
    val Figure = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 52.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.2).sp,
    )

    /** 卡片上的问题 / 卡片标题。 */
    val Question = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 25.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.4).sp,
    )

    /** 展开卡片、二级页大标题。 */
    val DetailQuestion = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.7).sp,
    )

    /** 行标题。 */
    val RowTitle = TextStyle(
        fontFamily = Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.5.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    )

    /** 分组小标题（sentence case，不用全大写）。 */
    val Section = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    )

    /** 助手气泡正文。 */
    val Bubble = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.5.sp,
        lineHeight = 23.sp,
    )

    /** 卡片上的两行解释。 */
    val Rationale = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    )

    /** 胶囊按钮文字。 */
    val Pill = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        lineHeight = 17.sp,
    )

    /** 正文。 */
    val Body = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )

    /** 辅助信息。 */
    val Meta = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    )

    /** 状态标签。 */
    val Tag = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 12.sp,
    )

    /** 底栏 tab 文字。 */
    val Tab = TextStyle(
        fontFamily = Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 12.sp,
    )
}
