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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.power.PowerMath
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.AppIcons
import com.chargewatch.app.ui.components.ChartLegend
import com.chargewatch.app.ui.components.ChartSeries
import com.chargewatch.app.ui.components.GradientCard
import com.chargewatch.app.ui.components.InfoRow
import com.chargewatch.app.ui.components.Pill
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.components.TimeSeriesChart
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DetailChart { POWER, TEMP, LEVEL }

@Composable
fun DetailScreen(
    session: ChargingSession,
    container: AppContainer,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chart by remember { mutableStateOf(DetailChart.POWER) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val settings = container.settings.current
    val metrics = session.primaryMetrics ?: session.finalMetrics
    val targetMetrics = session.targetMetrics ?: metrics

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
                text = "充电详情",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    scope.launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) {
                                container.exporter.exportSessionCsv(session)
                            }
                            container.exporter.shareCsv(file)
                        }.onFailure {
                            Toast.makeText(context, "分享失败：${it.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
            ) {
                Icon(Icons.Filled.Share, contentDescription = "分享 CSV")
            }
            IconButton(onClick = { showDeleteConfirm = true }) {
                Icon(Icons.Filled.Delete, contentDescription = "删除记录")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
        ) {
            item {
                GradientCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = Fmt.smartDateTime(session.startedAt),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (session.isTargetReached) {
                                    "达到 ${session.targetLevel}% 用时"
                                } else {
                                    "本次记录时长"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = Fmt.duration(
                                    session.targetDurationSec ?: session.totalDurationSec
                                        ?: metrics?.durationSec,
                                ),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${session.startLevel}% → ${session.endLevel}% · ${Fmt.plugLabel(session.plugType)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (session.isTargetReached) {
                            Pill(text = "${session.targetLevel}% 报告", color = ElectricGreen)
                        } else {
                            Pill(text = "未达标", color = Amber)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        HeroStat("充入电量", Fmt.mahWithUnit(targetMetrics?.chargedMah), ElectricGreen)
                        HeroStat("平均输出", Fmt.wattsWithUnit(targetMetrics?.avgOutputW), ElectricCyan)
                        HeroStat("最高温", Fmt.tempWithUnit(targetMetrics?.maxTempC), Amber)
                    }
                }
            }

            if (!session.isTargetReached) {
                item {
                    SectionCard {
                        Text(
                            text = "本次充电未达到 ${session.targetLevel}%，因此没有生成正式的 95% 报告；下方保留已采集到的完整数据。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "关键指标",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    InfoRow("平均输入功率", Fmt.wattsWithUnit(metrics?.avgInputW))
                    InfoRow("峰值输入功率", Fmt.wattsWithUnit(metrics?.peakInputW))
                    InfoRow("平均输出功率", Fmt.wattsWithUnit(metrics?.avgOutputW))
                    InfoRow("峰值输出功率", Fmt.wattsWithUnit(metrics?.peakOutputW))
                    InfoRow("充入能量", Fmt.whWithUnit(metrics?.energyInWh))
                    InfoRow("输入 / 输出能量", "${Fmt.whWithUnit(metrics?.energyInWh)} / ${Fmt.whWithUnit(metrics?.energyOutWh)}")
                    InfoRow("估算转换效率", Fmt.efficiency(metrics?.efficiencyPct))
                    InfoRow("最高 / 平均温度", "${Fmt.tempWithUnit(metrics?.maxTempC)} / ${Fmt.tempWithUnit(metrics?.avgTempC)}")
                    InfoRow("充电时长（整段）", Fmt.duration(session.totalDurationSec ?: metrics?.durationSec))
                    InfoRow("开始时间", Fmt.fullDateTime(session.startedAt))
                    InfoRow("结束时间", session.endedAt?.let { Fmt.fullDateTime(it) } ?: "记录中")
                    InfoRow("采样点", "${metrics?.sampleCount ?: session.samples.size}")
                    InfoRow("机型", session.deviceModel.ifBlank { "Android 设备" })
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "曲线",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = chart == DetailChart.POWER,
                            onClick = { chart = DetailChart.POWER },
                            label = { Text("功率") },
                        )
                        FilterChip(
                            selected = chart == DetailChart.TEMP,
                            onClick = { chart = DetailChart.TEMP },
                            label = { Text("温度") },
                        )
                        FilterChip(
                            selected = chart == DetailChart.LEVEL,
                            onClick = { chart = DetailChart.LEVEL },
                            label = { Text("电量") },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val points = session.samples
                    val timestamps = points.map { it.timestampMs }
                    val series = when (chart) {
                        DetailChart.POWER -> listOf(
                            ChartSeries("输出", ElectricCyan, points.map { it.powerOutW.toFloat() }, fill = true),
                            ChartSeries("输入", ElectricGreen, points.map { it.powerInW.toFloat() }),
                        )
                        DetailChart.TEMP -> listOf(
                            ChartSeries("电池温度", Amber, points.map { it.tempC.toFloat() }, fill = true),
                        )
                        DetailChart.LEVEL -> listOf(
                            ChartSeries("电量", ElectricGreen, points.map { it.level.toFloat() }, fill = true),
                        )
                    }
                    ChartLegend(series)
                    Spacer(Modifier.height(8.dp))
                    TimeSeriesChart(
                        timestamps = timestamps,
                        series = series,
                        height = 200.dp,
                        targetValue = when (chart) {
                            DetailChart.TEMP -> settings.tempThresholdC.toFloat()
                            DetailChart.LEVEL -> session.targetLevel.toFloat()
                            DetailChart.POWER -> null
                        },
                        targetLabel = when (chart) {
                            DetailChart.TEMP -> "提醒 ${Fmt.temp(settings.tempThresholdC)}°C"
                            DetailChart.LEVEL -> "目标 ${session.targetLevel}%"
                            DetailChart.POWER -> null
                        },
                        showTimeAxis = true,
                        yMinZero = chart != DetailChart.LEVEL,
                    )
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "数据说明",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "· 输入功率为电池端实测值（电压 × 电流）。\n" +
                            "· 输出功率优先来自充电器 sysfs 节点；不可读时为「输入功率 + 系统负载 ${Fmt.wattsWithUnit(settings.systemLoadW)}」估算。\n" +
                            "· 转化效率为估算值，仅供参考；不同充电阶段、温度与系统负载都会影响结果。\n" +
                            "· 本应用不 root、不修改任何系统节点，所有数据仅保存在本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = MaterialTheme.typography.bodySmall.lineHeight,
                    )
                    if (session.note.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "备注：${session.note}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Amber,
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val file = withContext(Dispatchers.IO) {
                                        container.exporter.exportSessionCsv(session)
                                    }
                                    container.exporter.shareCsv(file)
                                }.onFailure {
                                    Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("导出 CSV")
                    }
                    Button(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("返回记录列表")
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这条记录？") },
            text = { Text("删除后无法恢复，已导出的 CSV 文件不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    container.repository.delete(session.id)
                    onDeleted()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun HeroStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}
