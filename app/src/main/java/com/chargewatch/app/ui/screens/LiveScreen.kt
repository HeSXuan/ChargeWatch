package com.chargewatch.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargeState
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.LiveUiState
import com.chargewatch.app.core.model.PowerSource
import com.chargewatch.app.core.power.PowerMath
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.AppIcons
import com.chargewatch.app.ui.components.BatteryRing
import com.chargewatch.app.ui.components.ChartLegend
import com.chargewatch.app.ui.components.ChartSeries
import com.chargewatch.app.ui.components.GradientCard
import com.chargewatch.app.ui.components.InfoRow
import com.chargewatch.app.ui.components.MetricTile
import com.chargewatch.app.ui.components.Pill
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.components.TimeSeriesChart
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun LiveScreen(
    container: AppContainer,
    onOpenHistory: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val live by container.live.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000)
        }
    }

    val snapshot = live.snapshot
    val points = live.points
    val active = live.activeSession
    val activeDischarge = live.activeDischarge
    val recentPoints = remember(points) {
        val cutoff = points.lastOrNull()?.timestampMs?.minus(5 * 60_000L) ?: 0L
        points.filter { it.timestampMs >= cutoff }
    }
    val avgInputW = remember(recentPoints) {
        PowerMath.averagePowerW(recentPoints) { it.powerInW }
    }
    val etaMinutes = remember(snapshot?.level, active?.targetReachedAt, avgInputW, settings.effectiveCapacityMah) {
        if (snapshot == null || active == null || active.targetReachedAt != null) {
            null
        } else if (snapshot.level < active.targetLevel) {
            PowerMath.estimateEtaMinutes(
                level = snapshot.level,
                targetLevel = active.targetLevel,
                capacityMah = settings.effectiveCapacityMah,
                avgInputW = avgInputW,
            )
        } else {
            0.0
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = Dimens.screenPadding,
            end = Dimens.screenPadding,
            top = 8.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
    ) {
        item { LiveHeader(snapshot) }

        if (!live.serviceRunning) {
            item {
                ServiceStoppedCard(onStart = { container.startMonitoring() })
            }
        }

        if (snapshot == null) {
            item {
                SectionCard {
                    Text(
                        text = "正在读取电池数据…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@LazyColumn
        }

        if (snapshot.tempC >= settings.tempThresholdC && snapshot.isPlugged) {
            item { TemperatureBanner(snapshot.tempC, settings.tempThresholdC) }
        }

        item {
            PowerHeroCard(
                snapshot = snapshot,
                active = active,
                etaMinutes = etaMinutes,
                nowMs = nowMs,
                settings = settings,
                points = points,
            )
        }

        if (active != null && snapshot.isPlugged) {
            item { ActiveSessionCard(snapshot, active, points, nowMs, settings, onOpenHistory) }
        }
        if (snapshot.isPlugged && active == null) {
            item { WaitingCard(snapshot, onOpenHistory) }
        }
        if (!snapshot.isPlugged) {
            item {
                DischargeRecordCard(
                    snapshot = snapshot,
                    active = activeDischarge,
                    points = points,
                    nowMs = nowMs,
                    settings = settings,
                    onFinish = { container.finishDischargeRecord() },
                    onStart = { container.startDischargeRecord() },
                    onOpenHistory = onOpenHistory,
                )
            }
        }

        val latest = live.latestReport
        if (latest != null && latest.targetReachedAt != null &&
            nowMs - latest.targetReachedAt < 10 * 60_000L
        ) {
            item { NewReportCard(latest, onOpenSession) }
        }

        item {
            MetricsGrid(snapshot, active, activeDischarge, points, nowMs, settings.tempThresholdC)
        }

        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "实时功率曲线",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "最近 4 分钟",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Pill(text = "1 秒刷新")
                }
                Spacer(Modifier.height(12.dp))
                val chartPoints = points.takeLast(240)
                val timestamps = chartPoints.map { it.timestampMs }
                val series = listOf(
                    ChartSeries(
                        label = "充电器输出",
                        color = ElectricCyan,
                        values = chartPoints.map { it.powerOutW.toFloat() },
                        fill = true,
                    ),
                    ChartSeries(
                        label = "电池输入",
                        color = ElectricGreen,
                        values = chartPoints.map { it.powerInW.toFloat() },
                    ),
                )
                ChartLegend(series)
                Spacer(Modifier.height(8.dp))
                TimeSeriesChart(
                    timestamps = timestamps,
                    series = series,
                    height = 170.dp,
                    unit = "W",
                )
            }
        }

        item {
            DualPowerInfoCard(onOpenGuide)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("监测设置")
                }
                OutlinedButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("全部记录")
                }
            }
        }
    }
}

@Composable
private fun LiveHeader(snapshot: BatterySnapshot?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                text = "充电监测",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "无 root · 原生 API / 可选 ADB 深度",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val (text, color) = when {
            snapshot == null -> "读取中" to MaterialTheme.colorScheme.onSurfaceVariant
            snapshot.state == ChargeState.CHARGING -> "充电中" to ElectricGreen
            snapshot.state == ChargeState.FULL -> "已充满" to ElectricGreen
            snapshot.isPlugged -> "已接入" to ElectricCyan
            else -> "未充电" to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Pill(text = text, color = color)
    }
}

@Composable
private fun ServiceStoppedCard(onStart: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = Amber,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "监测服务未运行",
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "开启后会在后台每秒读取充电数据，并在达到目标电量时自动生成报告。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = onStart, shape = RoundedCornerShape(12.dp)) {
            Text("开启监测")
        }
    }
}

@Composable
private fun TemperatureBanner(tempC: Double, thresholdC: Double) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.padding(start = 10.dp)) {
            Text(
                text = "电池温度偏高 ${Fmt.tempWithUnit(tempC)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = "已超过提醒阈值 ${Fmt.tempWithUnit(thresholdC)}，建议暂停充电或改善散热。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun PowerHeroCard(
    snapshot: BatterySnapshot,
    active: com.chargewatch.app.core.model.ActiveSessionInfo?,
    etaMinutes: Double?,
    nowMs: Long,
    settings: com.chargewatch.app.data.AppSettings,
    points: List<com.chargewatch.app.core.model.SamplePoint>,
) {
    GradientCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PowerStat(
                modifier = Modifier.weight(1f),
                label = "输出功率",
                value = if (snapshot.isPlugged) Fmt.wattsValue(snapshot.powerOutW) else "—",
                tag = if (snapshot.isPlugged) Fmt.sourceLabel(snapshot.powerOutSource) else "未接入",
                tagColor = if (snapshot.powerOutSource == PowerSource.ESTIMATED) Amber else ElectricCyan,
                hint = "充电器端 · ${PowerMath.powerTierLabel(snapshot.powerOutW)}",
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(68.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            PowerStat(
                modifier = Modifier.weight(1f),
                label = "输入功率",
                value = if (snapshot.isPlugged) Fmt.wattsValue(snapshot.powerInW) else "—",
                tag = "实测",
                tagColor = ElectricGreen,
                hint = "电池端 · ${Fmt.voltageWithUnit(snapshot.voltageV)}",
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            BatteryRing(level = snapshot.level, targetLevel = settings.targetLevel)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(
                    text = when {
                        !snapshot.isPlugged -> "未连接充电器"
                        active?.targetReachedAt != null -> "已完成 ${active.targetLevel}% 目标"
                        snapshot.state == ChargeState.FULL -> "电池已充满"
                        else -> "正在充电"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (snapshot.isPlugged) {
                        "${Fmt.plugLabel(snapshot.plugType)} · ${Fmt.stateLabel(snapshot.state)}"
                    } else {
                        "接入充电器后自动开始记录"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if (snapshot.isPlugged) {
                    val target = active?.targetLevel ?: settings.targetLevel
                    Text(
                        text = when {
                            snapshot.level >= target -> "距离目标已达成"
                            etaMinutes != null -> "预计 ${Fmt.eta(etaMinutes)} 达到 $target%"
                            else -> "目标 $target% · 正在计算预计时间"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricGreen,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(
                            progress = { (snapshot.level / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = ElectricGreen,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (active != null) {
                            "本会话已持续 ${
                                Fmt.duration(
                                    ((nowMs - active.startedAt) / 1000).coerceAtLeast(0)
                                )
                            }"
                        } else {
                            "等待开始记录"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "提示：保持通知常驻，锁屏也能连续记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerStat(
    label: String,
    value: String,
    tag: String,
    tagColor: Color,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Pill(text = tag, color = tagColor)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "W",
                modifier = Modifier.padding(start = 3.dp, bottom = 7.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1,
        )
    }
}

@Composable
private fun ActiveSessionCard(
    snapshot: BatterySnapshot,
    active: com.chargewatch.app.core.model.ActiveSessionInfo,
    points: List<com.chargewatch.app.core.model.SamplePoint>,
    nowMs: Long,
    settings: com.chargewatch.app.data.AppSettings,
    onOpenHistory: () -> Unit,
) {
    val elapsed = ((nowMs - active.startedAt) / 1000).coerceAtLeast(0)
    val targetReached = active.targetReachedAt != null
    val peakOut = remember(points) {
        points.filter { it.timestampMs >= active.startedAt }.maxOfOrNull { it.powerOutW }
    }
    val chargedMah: Pair<Double, Boolean> = remember(points, snapshot.chargeCounterUAh) {
        val startCounter = points.firstOrNull { it.timestampMs >= active.startedAt }?.chargeCounterUAh
        val endCounter = snapshot.chargeCounterUAh
        if (startCounter != null && endCounter != null && endCounter > startCounter) {
            (endCounter - startCounter) / 1000.0 to false
        } else {
            val delta = (snapshot.level - active.startLevel).coerceAtLeast(0)
            settings.effectiveCapacityMah * delta / 100.0 to true
        }
    }
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "本次充电记录",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Pill(
                text = if (targetReached) "${active.targetLevel}% 报告已生成" else "记录中",
                color = if (targetReached) ElectricGreen else ElectricCyan,
            )
        }
        Spacer(Modifier.height(8.dp))
        InfoRow("开始时间", Fmt.clock(active.startedAt))
        InfoRow("已用时", Fmt.duration(elapsed))
        InfoRow("目标", "${active.targetLevel}%")
        InfoRow(
            "峰值输出",
            peakOut?.let { Fmt.wattsWithUnit(it) } ?: "—",
        )
        InfoRow(
            "本次充入",
            if (chargedMah.first > 0.0) {
                "${Fmt.mahWithUnit(chargedMah.first)}${if (chargedMah.second) "（估算）" else ""}"
            } else {
                "采集中"
            },
        )
        Spacer(Modifier.height(4.dp))
        val target = active.targetLevel
        val denominator = (target - active.startLevel).coerceAtLeast(1)
        val progress = ((snapshot.level - active.startLevel).toFloat() / denominator)
            .coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = if (targetReached) ElectricGreen else ElectricCyan,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (targetReached) {
                "达到目标时已自动保存报告，拔出后仍会补齐完整曲线。"
            } else {
                "达到 ${active.targetLevel}% 时立即保存报告，不依赖屏幕常亮。"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenHistory, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("查看历史记录")
        }
    }
}

@Composable
private fun DischargeRecordCard(
    snapshot: BatterySnapshot,
    active: com.chargewatch.app.core.model.ActiveDischargeInfo?,
    points: List<com.chargewatch.app.core.model.SamplePoint>,
    nowMs: Long,
    settings: com.chargewatch.app.data.AppSettings,
    onFinish: () -> Unit,
    onStart: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val consumed = remember(active?.id, snapshot.chargeCounterUAh, points) {
        if (active == null) {
            null
        } else {
            val startCounter = active.startChargeCounterUAh
                ?: points.firstOrNull { it.timestampMs >= active.startedAt }?.chargeCounterUAh
            val endCounter = snapshot.chargeCounterUAh
            if (startCounter != null && endCounter != null && endCounter < startCounter) {
                (startCounter - endCounter) / 1000.0 to false
            } else {
                val drop = (active.startLevel - snapshot.level).coerceAtLeast(0)
                settings.effectiveCapacityMah * drop / 100.0 to true
            }
        }
    }
    val avgDischargeW = remember(active?.id, points) {
        if (active == null) {
            null
        } else {
            val sessionPoints = points.filter { it.timestampMs >= active.startedAt }
            if (sessionPoints.isEmpty()) null
            else sessionPoints.map { abs(it.powerInW) }.filter { it.isFinite() }.average().takeIf { it.isFinite() }
        }
    }

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.Timer,
                    contentDescription = null,
                    tint = if (active != null) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "本次使用记录",
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Pill(
                text = if (active != null) "记录中" else "未开始",
                color = if (active != null) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (active != null) {
            val elapsed = ((nowMs - active.startedAt) / 1000).coerceAtLeast(0)
            val drop = (active.startLevel - snapshot.level).coerceAtLeast(0)
            InfoRow("开始时间", Fmt.clock(active.startedAt))
            InfoRow("已用时长", Fmt.duration(elapsed))
            InfoRow("电量变化", "${active.startLevel}% → ${snapshot.level}%（下降 $drop%）")
            InfoRow(
                "耗电",
                consumed?.let {
                    "${Fmt.mahWithUnit(it.first)}${if (it.second) "（估算）" else ""}"
                } ?: "采集中",
            )
            InfoRow("当前放电功率", Fmt.wattsWithUnit(abs(snapshot.powerInW)))
            InfoRow("平均放电功率", Fmt.wattsWithUnit(avgDischargeW))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onFinish,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("结束本次记录") }
                OutlinedButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("查看使用记录") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "插上充电器会自动结束并保存本次记录。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = if (settings.autoDischargeRecord) {
                    "拔掉充电器后会自动开始记录本次使用；若刚手动结束，可点下方按钮重新开始。"
                } else {
                    "自动使用记录已关闭，可手动开始记录本次使用。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onStart,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("开始记录本次使用") }
                OutlinedButton(
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("历史记录") }
            }
        }
    }
}

@Composable
private fun WaitingCard(snapshot: BatterySnapshot, onOpenHistory: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                AppIcons.Battery,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = if (snapshot.isPlugged) "等待开始记录" else "等待接入充电器",
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (snapshot.isPlugged) {
                "电量达到 100% 时暂不新建记录；电量回落后会自动开始。"
            } else {
                "插入充电器后自动开始记录，电量达到目标时生成数据，无需手动操作。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenHistory, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("查看历史记录")
        }
    }
}

@Composable
private fun NewReportCard(session: ChargingSession, onOpen: (String) -> Unit) {
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.Chart,
                    contentDescription = null,
                    tint = ElectricGreen,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "${session.targetLevel}% 充电报告已生成",
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Pill(text = "新", color = ElectricGreen)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ReportStat("用时", Fmt.duration(session.targetDurationSec))
            ReportStat("平均输出", Fmt.wattsWithUnit(session.targetMetrics?.avgOutputW))
            ReportStat("充入", Fmt.mahWithUnit(session.targetMetrics?.chargedMah))
        }
        TextButton(
            onClick = { onOpen(session.id) },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Text("查看完整报告")
        }
    }
}

@Composable
private fun ReportStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MetricsGrid(
    snapshot: BatterySnapshot,
    active: com.chargewatch.app.core.model.ActiveSessionInfo?,
    activeDischarge: com.chargewatch.app.core.model.ActiveDischargeInfo?,
    points: List<com.chargewatch.app.core.model.SamplePoint>,
    nowMs: Long,
    tempThreshold: Double,
) {
    val currentAbs = abs(snapshot.currentA)
    val currentUnit = if (currentAbs < 1.0) "mA" else "A"
    val currentValue = Fmt.current(snapshot.currentA)
    val tempColor = when {
        snapshot.tempC >= tempThreshold -> MaterialTheme.colorScheme.error
        snapshot.tempC >= tempThreshold - 3 -> Amber
        else -> ElectricCyan
    }
    val charged = remember(points, snapshot.chargeCounterUAh, active?.id) {
        val startCounter = active?.let { a ->
            points.firstOrNull { it.timestampMs >= a.startedAt }?.chargeCounterUAh
        }
        val endCounter = snapshot.chargeCounterUAh
        when {
            startCounter != null && endCounter != null && endCounter > startCounter ->
                "${Fmt.mah((endCounter - startCounter) / 1000.0)} mAh"
            active != null -> "采集中"
            else -> "—"
        }
    }
    val discharged = remember(points, snapshot.chargeCounterUAh, activeDischarge?.id) {
        val current = activeDischarge
        if (current == null || snapshot.isPlugged) {
            null
        } else {
            val startCounter = current.startChargeCounterUAh
                ?: points.firstOrNull { it.timestampMs >= current.startedAt }?.chargeCounterUAh
            val endCounter = snapshot.chargeCounterUAh
            when {
                startCounter != null && endCounter != null && endCounter < startCounter ->
                    "${Fmt.mah((startCounter - endCounter) / 1000.0)} mAh"
                else -> "采集中"
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = AppIcons.Bolt,
                label = "电池电压",
                value = Fmt.voltage(snapshot.voltageV),
                unit = "V",
                accent = ElectricCyan,
                modifier = Modifier.weight(1f),
            )
            MetricTile(
                icon = AppIcons.Battery,
                label = "电池电流",
                value = currentValue,
                unit = currentUnit,
                accent = ElectricGreen,
                modifier = Modifier.weight(1f),
                hint = if (snapshot.isPlugged) "流入电池" else "流出电池",
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                icon = AppIcons.Thermometer,
                label = "电池温度",
                value = Fmt.temp(snapshot.tempC),
                unit = "°C",
                accent = tempColor,
                modifier = Modifier.weight(1f),
                hint = "阈值 ${Fmt.tempWithUnit(tempThreshold)}",
            )
            MetricTile(
                icon = AppIcons.Timer,
                label = if (!snapshot.isPlugged) "本次耗电" else "本次充入",
                value = if (!snapshot.isPlugged) {
                    (discharged ?: "—").removeSuffix(" mAh")
                } else {
                    charged.removeSuffix(" mAh")
                },
                unit = if (!snapshot.isPlugged) {
                    if (discharged?.endsWith("mAh") == true) "mAh" else ""
                } else {
                    if (charged.endsWith("mAh")) "mAh" else ""
                },
                accent = Amber,
                modifier = Modifier.weight(1f),
                hint = if (!snapshot.isPlugged) {
                    activeDischarge?.let {
                        "已用 ${Fmt.duration(((nowMs - it.startedAt) / 1000).coerceAtLeast(0))}"
                    } ?: "未开始记录"
                } else {
                    active?.let { "已持续 ${Fmt.duration(((nowMs - it.startedAt) / 1000).coerceAtLeast(0))}" } ?: "等待充电"
                },
            )
        }
    }
}

@Composable
private fun DualPowerInfoCard(onOpenGuide: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "双功率是怎么来的？",
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "输入功率：电池电压 × 电池电流，系统 BatteryManager 实测。\n" +
                "输出功率：优先读取可访问的充电器 sysfs 节点；无权限时用「输入功率 + 系统负载」估算，并标注“估算”。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
        )
        TextButton(
            onClick = onOpenGuide,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) {
            Text("了解无 root 限制与校准")
        }
    }
}
