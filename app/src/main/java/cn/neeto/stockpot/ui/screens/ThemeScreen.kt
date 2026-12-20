package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.IconOption
import cn.neeto.stockpot.ui.components.IconSegmented
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.SectionTitle
import cn.neeto.stockpot.ui.components.overlayBottomPadding
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle
import cn.neeto.stockpot.ui.theme.PorcelainDeck
import java.util.Locale

/**
 * 外观页（原「主题」页）。
 *
 * 全应用统一到 Porcelain Deck 这一套设计语言（见根目录 DESIGN.md），
 * 不再有五套纸可挑；这里留深浅三档，再把当前模式下的 Token 色板和字样摆出来，
 * 让人一眼看清界面用的是哪几个颜色、哪两级字体。
 */
@Composable
fun ThemeScreen(
    vm: PotViewModel,
    onBack: () -> Unit,
) {
    val colors = LocalPotColors.current
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val dark = when (prefs.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val tokens = PorcelainDeck.palette(dark)

    Column(Modifier.fillMaxSize()) {
        EditorBar(title = "外观", onBack = onBack, onConfirm = null)

        LazyColumn(
            contentPadding = PaddingValues(
                start = PorcelainDeck.Space.screenMargin,
                end = PorcelainDeck.Space.screenMargin,
                top = 6.dp,
                bottom = overlayBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(PorcelainDeck.Space.cardGap),
        ) {
            item {
                PotCard {
                    SectionTitle("深浅")
                    Spacer(Modifier.height(12.dp))
                    IconSegmented(
                        options = listOf(
                            IconOption("system", "跟随系统", Icons.Outlined.BrightnessAuto),
                            IconOption("light", "浅色", Icons.Outlined.LightMode),
                            IconOption("dark", "深色", Icons.Outlined.DarkMode),
                        ),
                        selected = prefs.theme,
                        onSelect = vm::setTheme,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Porcelain Deck 只有一套纸：暖瓷画布上摞白色发丝线卡片，衬线提问、无衬线解释。深浅只换这套 Token 的明暗两份。",
                        style = PorcelainDeck.Meta.copy(fontSize = 13.sp),
                        color = colors.ink2,
                    )
                }
            }

            item {
                PotCard {
                    SectionTitle("色板 · ${if (dark) "深色" else "浅色"}")
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Swatch("瓷白", tokens.canvas, colors, Modifier.weight(1f))
                        Swatch("卡片", tokens.surface, colors, Modifier.weight(1f))
                        Swatch("墨黑", tokens.ink, colors, Modifier.weight(1f))
                        Swatch("陶土", tokens.accent, colors, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Swatch("气泡", tokens.bubble, colors, Modifier.weight(1f))
                        Swatch("瓷井", tokens.well, colors, Modifier.weight(1f))
                        Swatch("发丝线", tokens.hairline, colors, Modifier.weight(1f))
                        Swatch("次级字", tokens.secondary, colors, Modifier.weight(1f))
                    }
                }
            }

            item {
                PotCard {
                    SectionTitle("字样")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "这个月花得怎么样",
                        style = PorcelainDeck.Question,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "这个月和上个月比，餐饮多花了 ¥312，主要是周末那几顿。",
                        style = PorcelainDeck.Rationale,
                        color = colors.ink2,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "¥ 4,286.50",
                        style = MoneyStyle.copy(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "全站统一无衬线，标题正文同一套字；金额单独用 Barlow 等宽数字。",
                        style = PorcelainDeck.Meta.copy(fontSize = 13.sp),
                        color = colors.ink2,
                    )
                }
            }

            item {
                PotCard {
                    SectionTitle("记账约定")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(PorcelainDeck.Radius.chip))
                                .background(colors.chipButter),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("支", fontSize = 12.sp, color = colors.expense, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("支出用红", style = PorcelainDeck.Meta.copy(fontSize = 13.sp), color = colors.ink2)
                        Spacer(Modifier.width(18.dp))
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(PorcelainDeck.Radius.chip))
                                .background(colors.chipSage),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("收", fontSize = 12.sp, color = colors.income, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("收入用绿", style = PorcelainDeck.Meta.copy(fontSize = 13.sp), color = colors.ink2)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "支出红、收入绿仍然保留，只是音量压到陶土与鼠尾草那一档；其余界面只有墨黑、白与暖灰。",
                        style = PorcelainDeck.Meta.copy(fontSize = 13.sp),
                        color = colors.ink2,
                    )
                }
            }
        }
    }
}

@Composable
private fun Swatch(name: String, color: Color, colors: cn.neeto.stockpot.ui.theme.PotColors, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(color)
                .border(PorcelainDeck.Size.hairline, colors.lineStrong, shape),
        )
        Spacer(Modifier.height(5.dp))
        Text(name, style = PorcelainDeck.Tag, color = colors.ink)
        Text(
            String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF),
            fontSize = 10.sp,
            color = colors.ink3,
        )
    }
}
