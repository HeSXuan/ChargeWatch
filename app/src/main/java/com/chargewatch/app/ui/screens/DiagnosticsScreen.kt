package com.chargewatch.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.SysfsSnapshot
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.InfoRow
import com.chargewatch.app.ui.components.Pill
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun thermalStatusLabel(status: Int): String = when (status) {
    0 -> "正常"
    1 -> "轻度"
    2 -> "中度"
    3 -> "严重"
    4 -> "临界"
    5 -> "紧急"
    6 -> "关机级"
    else -> "未知"
}

@Composable
fun DiagnosticsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSelfTest: () -> Unit,
) {
    val live by container.live.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sysfs by remember { mutableStateOf<SysfsSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTick) {
        loading = true
        sysfs = withContext(Dispatchers.IO) {
            runCatching { container.sysfsProbe.probe(force = true) }.getOrNull()
        }
        loading = false
    }

    fun refresh() {
        refreshTick++
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = "高级诊断",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { refresh() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
            IconButton(
                onClick = {
                    scope.launch {
                        val snapshot = live.snapshot ?: return@launch
                        val text = buildString {
                            appendLine("ChargeWatch 诊断信息")
                            appendLine("机型：${snapshot.let { "${it.level}% ${it.state}" }}")
                            appendLine("电压：${Fmt.voltageWithUnit(snapshot.voltageV)}")
                            appendLine("电流：${Fmt.currentWithUnit(snapshot.currentA)}")
                            appendLine("电池输入：${Fmt.wattsWithUnit(snapshot.powerInW)}")
                            appendLine("充电器输出：${Fmt.wattsWithUnit(snapshot.powerOutW)}（${Fmt.sourceLabel(snapshot.powerOutSource)}）")
                            appendLine("温度：${Fmt.tempWithUnit(snapshot.tempC)}")
                            appendLine("电量计：${snapshot.chargeCounterUAh ?: "不可用"} µAh")
                            appendLine("能量计：${snapshot.energyCounterNWh ?: "不可用"} nWh")
                            appendLine("协商上限：${snapshot.negotiatedMaxPowerW?.let { Fmt.wattsWithUnit(it) } ?: "不可用"}")
                            appendLine()
                            appendLine("sysfs 可读节点：")
                            sysfs?.nodes?.filter { it.readable }?.forEach {
                                appendLine("${it.path} = ${it.rawValue} (${it.parsedValue ?: "-"}${it.unit})")
                            }
                        }
                        withContext(Dispatchers.Main) {
                            container.exporter.shareText(text)
                        }
                    }
                },
            ) {
                Icon(Icons.Filled.Share, contentDescription = "分享诊断信息")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
        ) {
            item {
                SectionCard {
                    Text(
                        text = "系统 BatteryManager 原始数据",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    val s = live.snapshot
                    if (s == null) {
                        Text(
                            text = "暂无数据，请确认监测服务已开启。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        InfoRow("状态 / 接入", "${Fmt.stateLabel(s.state)} / ${Fmt.plugLabel(s.plugType)}")
                        InfoRow("电量", Fmt.percent(s.level))
                        InfoRow("电池电压", Fmt.voltageWithUnit(s.voltageV))
                        InfoRow("电池电流", Fmt.currentWithUnit(s.currentA))
                        InfoRow("电池输入功率", Fmt.wattsWithUnit(s.powerInW))
                        InfoRow("充电器输出功率", "${Fmt.wattsWithUnit(s.powerOutW)}（${Fmt.sourceLabel(s.powerOutSource)}）")
                        InfoRow("电池温度", Fmt.tempWithUnit(s.tempC))
                        InfoRow("电量计", s.chargeCounterUAh?.let { "$it µAh" } ?: "不可用")
                        InfoRow("能量计", s.energyCounterNWh?.let { "$it nWh" } ?: "不可用")
                        InfoRow(
                            "广播最大充电电流",
                            s.maxChargingCurrentA?.let { Fmt.currentWithUnit(it) } ?: "未广播",
                        )
                        InfoRow(
                            "广播最大充电电压",
                            s.maxChargingVoltageV?.let { Fmt.voltageWithUnit(it) } ?: "未广播",
                        )
                        InfoRow(
                            "协商功率上限",
                            s.negotiatedMaxPowerW?.let { Fmt.wattsWithUnit(it) } ?: "不可用",
                        )
                        InfoRow("电池健康代码", s.batteryHealth.toString())
                        InfoRow("电池技术", s.technology ?: "未知")
                        InfoRow("循环次数", s.cycleCount?.toString() ?: "未广播")
                        InfoRow("系统热状态", thermalStatusLabel(s.thermalStatus))
                        InfoRow(
                            "热余量",
                            s.thermalHeadroom?.let {
                                String.format(java.util.Locale.CHINA, "%.2f", it)
                            } ?: "不可用",
                        )
                    }
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "sysfs 只读探测",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Android 9+ 起，普通应用读取 /sys/class/power_supply 通常被 SELinux 拦截。“权限不足”是正常现象，不影响电池侧实测值。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    val readable = sysfs?.nodes?.count { it.readable } ?: 0
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(
                            text = if (loading) "探测中…" else "可读 $readable / ${sysfs?.nodes?.size ?: 0}",
                            color = if (readable > 0) ElectricGreen else Amber,
                        )
                        if (sysfs?.chargerPowerW != null) {
                            Pill(
                                text = "充电器实测 ${Fmt.wattsWithUnit(sysfs?.chargerPowerW)}",
                                color = ElectricGreen,
                            )
                        } else {
                            Pill(text = "充电器侧不可读", color = ElectricCyan)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { refresh() }) { Text("重新探测") }
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "原始节点",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "仅展示路径与只读值；应用不会写入任何节点。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(sysfs?.nodes ?: emptyList()) { node ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = node.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Pill(
                            text = if (node.readable) "可读" else "不可读",
                            color = if (node.readable) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = node.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (node.readable) {
                            "原始值 ${node.rawValue} → ${node.parsedValue ?: "—"}${node.unit.let { if (it.isBlank()) "" else " $it" }}"
                        } else {
                            node.error ?: "不可读"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (node.readable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = onOpenSelfTest,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("运行计算逻辑自检")
                }
            }

            item {
                Text(
                    text = "提示：不同 MIUI / HyperOS 版本开放的节点不同，升级系统后探测结果可能变化。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
