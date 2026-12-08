package com.chargewatch.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.AppIcons
import com.chargewatch.app.ui.components.EmptyState
import com.chargewatch.app.ui.components.Pill
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class HistoryMode { CHARGE, DISCHARGE }
private enum class ChargeFilter { ALL, TARGET, PARTIAL }

@Composable
fun HistoryScreen(
    container: AppContainer,
    onOpenSession: (String) -> Unit,
    onOpenDischarge: (String) -> Unit,
) {
    val chargeSessions by container.repository.sessions.collectAsStateWithLifecycle()
    val dischargeSessions by container.dischargeRepository.sessions.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(HistoryMode.CHARGE) }
    var filter by rememberSaveable { mutableStateOf(ChargeFilter.ALL) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val filteredCharge = remember(chargeSessions, filter) {
        when (filter) {
            ChargeFilter.ALL -> chargeSessions
            ChargeFilter.TARGET -> chargeSessions.filter { it.isTargetReached }
            ChargeFilter.PARTIAL -> chargeSessions.filter { it.isPartial }
        }
    }
    val reached = chargeSessions.count { it.isTargetReached }
    val avgChargeDuration = chargeSessions.mapNotNull { it.targetDurationSec }
        .takeIf { it.isNotEmpty() }?.average()
    val avgDischargeDuration = dischargeSessions.mapNotNull { it.durationSec }
        .takeIf { it.isNotEmpty() }?.average()
    val avgConsumed = dischargeSessions.mapNotNull { it.metrics?.consumedMah }
        .takeIf { it.isNotEmpty() }?.average()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "记录",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "充电 95% 报告 · 放电 A%→B% 使用记录",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                if (mode == HistoryMode.CHARGE) {
                                    container.exporter.exportAllCsv(chargeSessions)
                                } else {
                                    container.exporter.exportAllDischargeCsv(dischargeSessions)
                                }
                            }
                            runCatching { container.exporter.shareCsv(file) }
                                .onFailure {
                                    Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                    enabled = if (mode == HistoryMode.CHARGE) chargeSessions.isNotEmpty() else dischargeSessions.isNotEmpty(),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "导出全部 CSV")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == HistoryMode.CHARGE,
                    onClick = { mode = HistoryMode.CHARGE },
                    label = { Text("充电记录") },
                )
                FilterChip(
                    selected = mode == HistoryMode.DISCHARGE,
                    onClick = { mode = HistoryMode.DISCHARGE },
                    label = { Text("使用记录（放电）") },
                )
            }
        }

        if (mode == HistoryMode.CHARGE) {
            if (chargeSessions.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryTile("记录总数", "${chargeSessions.size}", "次", Modifier.weight(1f))
                        SummaryTile("已达标", "$reached", "次", Modifier.weight(1f), ElectricGreen)
                        SummaryTile("平均用时", Fmt.duration(avgChargeDuration?.toLong()), "", Modifier.weight(1f), ElectricCyan)
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = filter == ChargeFilter.ALL,
                            onClick = { filter = ChargeFilter.ALL },
                            label = { Text("全部") },
                        )
                        FilterChip(
                            selected = filter == ChargeFilter.TARGET,
                            onClick = { filter = ChargeFilter.TARGET },
                            label = { Text("已达标") },
                        )
                        FilterChip(
                            selected = filter == ChargeFilter.PARTIAL,
                            onClick = { filter = ChargeFilter.PARTIAL },
                            label = { Text("未达标") },
                        )
                    }
                }
            }
            if (filteredCharge.isEmpty()) {
                item {
                    EmptyState(
                        icon = AppIcons.Chart,
                        title = if (chargeSessions.isEmpty()) "还没有充电记录" else "没有符合条件的记录",
                        message = if (chargeSessions.isEmpty()) {
                            "插入充电器后会自动开始记录，电量达到目标（默认 95%）时生成报告。"
                        } else {
                            "切换筛选条件试试。"
                        },
                    )
                }
            } else {
                items(filteredCharge, key = { it.id }) { session ->
                    ChargeSessionCard(session, onClick = { onOpenSession(session.id) })
                }
            }
        } else {
            if (dischargeSessions.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryTile("使用记录", "${dischargeSessions.size}", "次", Modifier.weight(1f))
                        SummaryTile("平均时长", Fmt.duration(avgDischargeDuration?.toLong()), "", Modifier.weight(1f), ElectricCyan)
                        SummaryTile("平均耗电", Fmt.mah(avgConsumed), "mAh", Modifier.weight(1f), Amber)
                    }
                }
            }
            if (dischargeSessions.isEmpty()) {
                item {
                    EmptyState(
                        icon = AppIcons.Battery,
                        title = "还没有使用记录",
                        message = "拔掉充电器后会自动记录本次使用：从 A% 用到 B%、用了多久、耗了多少电；插上充电器时自动结束。",
                    )
                }
            } else {
                items(dischargeSessions, key = { it.id }) { session ->
                    DischargeSessionCard(session, onClick = { onOpenDischarge(session.id) })
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier,
    accent: Color = MaterialTheme.colorScheme.onSurface,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
    ) {
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                )
                if (unit.isNotBlank()) {
                    Text(
                        text = " $unit",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChargeSessionCard(session: ChargingSession, onClick: () -> Unit) {
    val metrics = session.primaryMetrics
    SectionCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = Fmt.smartDateTime(session.startedAt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${session.startLevel}% → ${session.endLevel}% · ${Fmt.plugLabel(session.plugType)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (session.isTargetReached) {
                Pill(text = "${session.targetLevel}% 报告", color = ElectricGreen)
            } else {
                Pill(text = "未达标", color = Amber)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (session.isTargetReached) "达到 ${session.targetLevel}% 用时" else "已记录时长",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Fmt.duration(session.targetDurationSec ?: session.totalDurationSec),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "平均输出",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Fmt.wattsWithUnit(metrics?.avgOutputW),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = ElectricCyan,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CardMiniStat("充入电量", Fmt.mahWithUnit(metrics?.chargedMah))
            CardMiniStat("峰值输出", Fmt.wattsWithUnit(metrics?.peakOutputW))
            CardMiniStat("最高温度", Fmt.tempWithUnit(metrics?.maxTempC))
            CardMiniStat("样本", "${metrics?.sampleCount ?: 0}")
        }
    }
}

@Composable
private fun DischargeSessionCard(session: DischargeSession, onClick: () -> Unit) {
    val metrics = session.metrics
    SectionCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = Fmt.smartDateTime(session.startedAt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${session.startLevel}% → ${session.endLevel}% · 使用记录",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                text = if (session.manual) "手动记录" else "自动记录",
                color = if (session.manual) ElectricCyan else ElectricGreen,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "使用时长",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Fmt.duration(session.durationSec),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "电量下降 ${session.levelDrop}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "耗电",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Fmt.mahWithUnit(metrics?.consumedMah),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Amber,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CardMiniStat("平均放电", Fmt.wattsWithUnit(metrics?.avgPowerW))
            CardMiniStat("峰值放电", Fmt.wattsWithUnit(metrics?.peakPowerW))
            CardMiniStat("最高温度", Fmt.tempWithUnit(metrics?.maxTempC))
            CardMiniStat("样本", "${metrics?.sampleCount ?: 0}")
        }
    }
}

@Composable
private fun CardMiniStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
