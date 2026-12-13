package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.core.item.ItemMath
import cn.neeto.stockpot.core.model.ItemStatus
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.SectionTitle
import cn.neeto.stockpot.ui.components.Segmented
import cn.neeto.stockpot.ui.theme.LocalPotColors

/**
 * 物品相关设置。
 *
 * 三件事：展示图长什么样（白边、抠图力度、底色）、成本怎么摊（每天/每次）、
 * 物品总值算不算进净资产。
 *
 * 「重新生成」放在编辑页，不在这儿：改了参数立刻把所有物品重算一遍，
 * 几十张图在手机上要转半分钟，用户多半只是为了下一张调一调。
 */
@Composable
fun ItemSettingsScreen(
    vm: PotViewModel,
    onBack: () -> Unit,
) {
    val colors = LocalPotColors.current
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val items = ledger.items
    val active = items.filter { it.status == ItemStatus.IN_USE || it.status == ItemStatus.IDLE }

    Column(Modifier.fillMaxSize()) {
        EditorBar(title = "物品", onBack = onBack, onConfirm = null)

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                PotCard {
                    SectionTitle("展示图")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "拍照之后抠成白底、加一圈白边。白边和留白都在本机算。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("谁来勾主体", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                    Spacer(Modifier.height(8.dp))
                    Segmented(
                        options = listOf("local" to "本机", "cloud" to "服务器"),
                        selected = prefs.itemCutoutMode,
                        onSelect = { vm.setItemCutoutMode(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (prefs.itemCutoutMode == "cloud") {
                            "照片会发到 ${vm.serverUrl} 上跑分割模型，背景再乱也能认出主体；" +
                                "服务器没装模型或连不上时自动退回本机算法。"
                        } else {
                            "在本机用背景色泛洪抠图，照片不出这台手机；背景干净（桌面、白纸、纯色台面）时够用，" +
                                "太乱会退回「相框」样子。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    SliderRow(
                        label = "白边粗细",
                        value = "${prefs.itemEdge} px",
                        hint = if (prefs.itemEdge == 0) "不描白边，只抠图" else "边缘一圈白，像商品图",
                        slider = {
                            Slider(
                                value = prefs.itemEdge.toFloat(),
                                onValueChange = { vm.setItemEdge(it.toInt()) },
                                valueRange = 0f..32f,
                                steps = 15,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.brand,
                                    activeTrackColor = colors.brand,
                                    inactiveTrackColor = colors.line,
                                ),
                            )
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    SliderRow(
                        label = "抠图力度",
                        value = toleranceLabel(prefs.itemTolerance),
                        hint = "背景越花越要往右；浅色物品被啃掉一块就往左",
                        slider = {
                            Slider(
                                value = prefs.itemTolerance.toFloat(),
                                onValueChange = { vm.setItemTolerance(it.toInt()) },
                                valueRange = 0f..120f,
                                steps = 23,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.brand,
                                    activeTrackColor = colors.brand,
                                    inactiveTrackColor = colors.line,
                                ),
                            )
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("底色", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                    Spacer(Modifier.height(8.dp))
                    Segmented(
                        options = listOf("transparent" to "透明", "white" to "白色"),
                        selected = prefs.itemBackdrop,
                        onSelect = { vm.setItemBackdrop(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "透明底的图放在卡片上会跟着主题变，白色底适合直接发出去。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                    )
                }
            }

            item {
                PotCard {
                    SectionTitle("成本")
                    Spacer(Modifier.height(14.dp))
                    Text("卡片上显示哪种", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                    Spacer(Modifier.height(8.dp))
                    Segmented(
                        options = listOf("day" to "每天", "use" to "每次"),
                        selected = prefs.itemCostMode,
                        onSelect = { vm.setItemCostMode(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (prefs.itemCostMode == "use") {
                            "按次摊：价格 ÷ 用过的次数。适合球鞋、相机这类「用一次值不值」的东西。"
                        } else {
                            "按天摊：价格 ÷ 从买到今天的天数。退役的算到退役那天为止。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Hairline()
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("算进净资产", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (prefs.itemCountInAssets) {
                                    "物品总值会加进资产页的净资产，并单独占一格「物品」"
                                } else {
                                    "现在只单独看着玩，不影响净资产——二手价太主观"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.ink3,
                                lineHeight = 17.sp,
                            )
                        }
                        Switch(
                            checked = prefs.itemCountInAssets,
                            onCheckedChange = { vm.setItemCountInAssets(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.onBrand,
                                checkedTrackColor = colors.brand,
                            ),
                        )
                    }
                }
            }

            item {
                PotCard {
                    SectionTitle("现在")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "${items.size} 件 · ${active.size} 件在用 · 总值 ${cn.neeto.stockpot.core.data.Fmt.yuan(
                            ItemMath.totalValue(items),
                        )} · 每天 ${cn.neeto.stockpot.core.data.Fmt.yuan(ItemMath.totalDailyCost(items))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink2,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "设置只影响以后生成和卡片上的口径，已有的图和记录不会变。改完去编辑页点「重新生成」。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: String,
    hint: String,
    slider: @Composable () -> Unit,
) {
    val colors = LocalPotColors.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.brand)
        }
        slider()
        Text(hint, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
    }
}

private fun toleranceLabel(value: Int): String = when {
    value <= 25 -> "很保守"
    value <= 50 -> "标准"
    value <= 80 -> "积极"
    else -> "很激进"
}
