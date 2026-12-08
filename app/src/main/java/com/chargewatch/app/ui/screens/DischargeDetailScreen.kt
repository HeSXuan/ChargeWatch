package com.chargewatch.app.ui.screens

import android.widget.Toast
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
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.data.AppContainer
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

private enum class DischargeChart { POWER, TEMP, LEVEL }

@Composable
fun DischargeDetailScreen(
    session: DischargeSession,
    container: AppContainer,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chart by remember { mutableStateOf(DischargeChart.POWER) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val settings = container.settings.current
    val metrics = session.metrics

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
                text = "使用记录详情",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    scope.launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) {
                                container.exporter.exportDischargeCsv(session)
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
                                text = "本次使用时长",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = Fmt.duration(session.durationSec ?: metrics?.durationSec),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${session.startLevel}% → ${session.endLevel}% · 电量下降 ${session.levelDrop}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Pill(
                            text = if (session.manual) "手动记录" else "自动记录",
                            color = if (session.manual) ElectricCyan else ElectricGreen,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        HeroStat("耗电", Fmt.mahWithUnit(metrics?.consumedMah), Amber)
                        HeroStat("平均放电", Fmt.wattsWithUnit(metrics?.avgPowerW), ElectricCyan)
                        HeroStat("最高温", Fmt.tempWithUnit(metrics?.maxTempC), Amber)
                    }
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "使用统计",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    InfoRow("开始 → 结束", "${session.startLevel}% → ${session.endLevel}%")
                    InfoRow("使用时长", Fmt.duration(session.durationSec ?: metrics?.durationSec))
                    InfoRow("耗电电量", Fmt.mahWithUnit(metrics?.consumedMah))
                    InfoRow("耗电来源", if (metrics?.consumedEstimated == true) "容量 × 电量差（估算）" else "电量计实测")
                    InfoRow("平均放电功率", Fmt.wattsWithUnit(metrics?.avgPowerW))
                    InfoRow("峰值放电功率", Fmt.wattsWithUnit(metrics?.peakPowerW))
                    InfoRow("放电能量", Fmt.whWithUnit(metrics?.energyWh))
                    InfoRow("最高 / 平均温度", "${Fmt.tempWithUnit(metrics?.maxTempC)} / ${Fmt.tempWithUnit(metrics?.avgTempC)}")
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
                            selected = chart == DischargeChart.POWER,
                            onClick = { chart = DischargeChart.POWER },
                            label = { Text("放电功率") },
                        )
                        FilterChip(
                            selected = chart == DischargeChart.TEMP,
                            onClick = { chart = DischargeChart.TEMP },
                            label = { Text("温度") },
                        )
                        FilterChip(
                            selected = chart == DischargeChart.LEVEL,
                            onClick = { chart = DischargeChart.LEVEL },
                            label = { Text("电量") },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val points = session.samples
                    val timestamps = points.map { it.timestampMs }
                    val series = when (chart) {
                        DischargeChart.POWER -> listOf(
                            ChartSeries(
                                label = "放电功率",
                                color = ElectricCyan,
                                values = points.map { kotlin.math.abs(it.powerInW).toFloat() },
                                fill = true,
                            ),
                        )
                        DischargeChart.TEMP -> listOf(
                            ChartSeries("电池温度", Amber, points.map { it.tempC.toFloat() }, fill = true),
                        )
                        DischargeChart.LEVEL -> listOf(
                            ChartSeries("电量", ElectricGreen, points.map { it.level.toFloat() }, fill = true),
                        )
                    }
                    ChartLegend(series)
                    Spacer(Modifier.height(8.dp))
                    TimeSeriesChart(
                        timestamps = timestamps,
                        series = series,
                        height = 200.dp,
                        targetValue = if (chart == DischargeChart.TEMP) settings.tempThresholdC.toFloat() else null,
                        targetLabel = if (chart == DischargeChart.TEMP) "提醒 ${Fmt.temp(settings.tempThresholdC)}°C" else null,
                        showTimeAxis = true,
                        yMinZero = chart != DischargeChart.LEVEL,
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
                        text = "· 自动记录：拔掉充电器开始，插上充电器结束；也可在实时页手动开始/结束。\n" +
                            "· 耗电电量优先使用系统电量计差值；不可用时用「电池容量 ${Fmt.mahWithUnit(settings.effectiveCapacityMah)} × 电量下降」估算。\n" +
                            "· 放电功率为电池输出功率（电流流出），包含屏幕、SoC、信号等整机功耗。\n" +
                            "· 使用时长按实际系统时间计算，锁屏/待机也会计入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                        container.exporter.exportDischargeCsv(session)
                                    }
                                    container.exporter.shareCsv(file)
                                }.onFailure {
                                    Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("导出 CSV") }
                    Button(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("返回记录列表") }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这条使用记录？") },
            text = { Text("删除后无法恢复，已导出的 CSV 不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    container.dischargeRepository.delete(session.id)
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
