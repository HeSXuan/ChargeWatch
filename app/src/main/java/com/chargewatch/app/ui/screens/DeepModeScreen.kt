package com.chargewatch.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.chargewatch.app.core.model.DeepReadResult
import com.chargewatch.app.core.model.DeepSnapshot
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.data.UsageSummary
import com.chargewatch.app.ui.components.InfoRow
import com.chargewatch.app.ui.components.Pill
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ADB 深度模式：
 * - 电脑脚本把 dumpsys/thermalservice/batterystats 通过 ADB 广播发送给 App；
 * - App 免 INTERNET、免 root 读取展示；
 * - 同时展示 UsageStats 的本机屏幕使用/解锁数据（需授权）。
 */
@Composable
fun DeepModeScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deepResult by remember { mutableStateOf<DeepReadResult?>(null) }
    var usage by remember { mutableStateOf<UsageSummary?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTick) {
        refreshing = true
        deepResult = withContext(Dispatchers.IO) { container.deepBridge.read() }
        usage = withContext(Dispatchers.IO) { container.usageStats.readLast24h() }
        // 将 dumpsys 学到的实际容量同步为 App 估算容量
        runCatching {
            if (container.settings.current.autoLearnCapacity) {
                container.deepBridge.applyLearnedCapacity(container.settings, deepResult?.snapshot)
            }
        }
        refreshing = false
    }

    // 桥接运行时每 5 秒自动刷新
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            refreshTick++
        }
    }

    val snapshot = deepResult?.snapshot
    val age = deepResult?.fileAgeMs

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
                text = "ADB 深度模式",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { refreshTick++ }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
        ) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "电脑 ADB 桥接",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = when {
                                    snapshot != null && age != null && age < 60_000 -> "数据正常 · ${age / 1000} 秒前更新"
                                    snapshot != null && age != null -> "数据已过期 · ${Fmt.duration(age / 1000)}前"
                                    else -> deepResult?.error ?: "等待电脑端启动脚本"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (snapshot != null && age != null && age < 60_000) ElectricGreen else Amber,
                            )
                        }
                        Pill(
                            text = if (snapshot != null) "已连接" else "未连接",
                            color = if (snapshot != null) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "在电脑上运行（手机保持 USB 连接）：",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "powershell -ExecutionPolicy Bypass -File tools\\adb_deep_bridge.ps1",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { copyDeepCommand(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("复制命令") }
                        OutlinedButton(
                            onClick = { container.usageStats.openUsageAccessSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("使用情况授权") }
                    }
                    Text(
                        text = "电脑脚本读取 dumpsys battery / thermalservice / batterystats，通过 ADB 广播写入 App 内部文件；App 无网络/存储权限。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            if (snapshot != null) {
                item { DeepBatteryCard(snapshot) }
                item { DeepThermalCard(snapshot) }
                item { DeepBatteryStatsCard(snapshot) }
                if (snapshot.topApps.isNotEmpty()) {
                    item { DeepTopAppsCard(snapshot) }
                }
                item { DeepDisplayWifiCard(snapshot) }
            }

            item { UsageAccessCard(container, usage) }

            item {
                Text(
                    text = "深度模式依赖 ADB；不 root、不修改系统设置。数据仅用于本机展示。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (refreshing) {
                item {
                    Text(
                        text = "正在刷新…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeepBatteryCard(snapshot: DeepSnapshot) {
    val b = snapshot.battery
    SectionCard {
        Text(
            text = "系统底层电池数据",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        InfoRow("电量", b.level?.let { "$it%" } ?: "—")
        InfoRow("电压", b.voltageMv?.let { "${it} mV" } ?: "—")
        InfoRow("温度", b.tempC?.let { Fmt.tempWithUnit(it) } ?: "—")
        InfoRow("电量计", b.chargeCounterMah?.let { Fmt.mahWithUnit(it) } ?: "—")
        InfoRow("最大充电电流", b.maxCurrentMa?.let { "${it} mA" } ?: "—")
        InfoRow("最大充电电压", b.maxVoltageMv?.let { "${it} mV" } ?: "—")
        InfoRow(
            "电源",
            when {
                b.wirelessPowered == true -> "无线充电"
                b.acPowered == true -> "有线充电"
                else -> "电池供电"
            },
        )
    }
}

@Composable
private fun DeepThermalCard(snapshot: DeepSnapshot) {
    val t = snapshot.thermal
    SectionCard {
        Text(
            text = "热管理与温度传感器",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        InfoRow("热状态", thermalLabel(t.status))
        InfoRow("电池 / 外壳", "${t.batteryC?.let { Fmt.tempWithUnit(it) } ?: "—"} / ${t.skinC?.let { Fmt.tempWithUnit(it) } ?: "—"}")
        InfoRow("CPU 最高 / 平均", "${t.cpuMaxC?.let { Fmt.tempWithUnit(it) } ?: "—"} / ${t.cpuAvgC?.let { Fmt.tempWithUnit(it) } ?: "—"}")
        InfoRow("GPU 最高", t.gpuMaxC?.let { Fmt.tempWithUnit(it) } ?: "—")
        InfoRow("NPU 最高", t.npuMaxC?.let { Fmt.tempWithUnit(it) } ?: "—")
        if (t.zones.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "传感器：" + t.zones.take(8).joinToString("  ") {
                    "${it.name} ${Fmt.temp(it.tempC)}°"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeepBatteryStatsCard(snapshot: DeepSnapshot) {
    val s = snapshot.stats
    SectionCard {
        Text(
            text = "电池统计（上次充电周期）",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        InfoRow("系统估算容量", s.estimatedCapacityMah?.let { Fmt.mahWithUnit(it) } ?: "—")
        InfoRow("系统学习容量", s.learnedCapacityMah?.let { Fmt.mahWithUnit(it) } ?: "—")
        InfoRow("学习范围", "${s.minLearnedMah?.let { Fmt.mah(it) } ?: "—"} ~ ${s.maxLearnedMah?.let { Fmt.mah(it) } ?: "—"} mAh")
        InfoRow("在电池上时间", s.timeOnBatterySec?.let { Fmt.duration(it) } ?: "—")
        InfoRow("亮屏时间", s.screenOnSec?.let { Fmt.duration(it) } ?: "—")
        InfoRow("总放电", s.dischargeMah?.let { Fmt.mahWithUnit(it) } ?: "—")
        InfoRow("亮屏 / 熄屏放电", "${s.screenOnDischargeMah?.let { Fmt.mahWithUnit(it) } ?: "—"} / ${s.screenOffDischargeMah?.let { Fmt.mahWithUnit(it) } ?: "—"}")
        InfoRow("Wi-Fi / 蓝牙耗电", "${s.wifiDrainMah?.let { Fmt.mahWithUnit(it) } ?: "—"} / ${s.bluetoothDrainMah?.let { Fmt.mahWithUnit(it) } ?: "—"}")
        InfoRow("部分唤醒锁", s.partialWakelockSec?.let { Fmt.duration(it) } ?: "—")
    }
}

@Composable
private fun DeepTopAppsCard(snapshot: DeepSnapshot) {
    val context = LocalContext.current
    val labels = remember(snapshot.topApps) {
        snapshot.topApps.associate { it.packageName to appLabel(context, it.packageName) }
    }
    SectionCard {
        Text(
            text = "高耗电应用（系统估算）",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        snapshot.topApps.take(8).forEach { app ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = app.label ?: labels[app.packageName] ?: app.packageName ?: "UID ${app.uid}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = app.packageName ?: "UID ${app.uid}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = Fmt.mahWithUnit(app.totalMah),
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun DeepDisplayWifiCard(snapshot: DeepSnapshot) {
    SectionCard {
        Text(
            text = "屏幕与网络",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        val d = snapshot.display
        InfoRow(
            "当前显示",
            if (d.width != null && d.height != null) "${d.width} × ${d.height}" else "—",
        )
        InfoRow("当前刷新率", d.refreshRate?.let { String.format(java.util.Locale.CHINA, "%.0f Hz", it) } ?: "—")
        val w = snapshot.wifi
        InfoRow("Wi-Fi", w.ssid ?: "—")
        InfoRow("信号 / 速率", "${w.rssi?.let { "$it dBm" } ?: "—"} / ${w.linkSpeedMbps?.let { "$it Mbps" } ?: "—"}")
        InfoRow("频段", w.frequencyMhz?.let { "$it MHz" } ?: "—")
    }
}

@Composable
private fun UsageAccessCard(container: AppContainer, usage: UsageSummary?) {
    val context = LocalContext.current
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "本机使用情况",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (usage?.available == true) "最近 24 小时（UsageStats）" else "需要「使用情况访问」权限",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                text = if (usage?.available == true) "已授权" else "未授权",
                color = if (usage?.available == true) ElectricGreen else Amber,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (usage?.available == true) {
            InfoRow("亮屏时长", Fmt.duration(usage.screenOnMs / 1000))
            InfoRow("解锁次数", "${usage.unlockCount} 次")
            usage.topApps.take(5).forEach { app ->
                InfoRow(app.label, Fmt.duration(app.foregroundMs / 1000))
            }
        } else {
            Text(
                text = "授权后可以读取亮屏时长、解锁次数和前台应用使用时长；不会读取应用内容。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { container.usageStats.openUsageAccessSettings(context) },
                shape = RoundedCornerShape(12.dp),
            ) { Text("去授权") }
            if (usage?.error != null) {
                Text(
                    text = usage.error,
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber,
                )
            }
        }
    }
}

private fun appLabel(context: Context, packageName: String?): String? {
    val pkg = packageName ?: return null
    return try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getApplicationInfo(pkg, 0)
        }
        context.packageManager.getApplicationLabel(info).toString()
    } catch (_: Exception) {
        null
    }
}

private fun thermalLabel(status: Int?): String = when (status) {
    0 -> "正常"
    1 -> "轻度"
    2 -> "中度"
    3 -> "严重"
    4 -> "临界"
    5 -> "紧急"
    6 -> "关机级"
    else -> "未知"
}

private fun copyDeepCommand(context: Context) {
    val command = "powershell -ExecutionPolicy Bypass -File tools\\adb_deep_bridge.ps1"
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("ChargeWatch ADB", command))
    Toast.makeText(context, "已复制 ADB 桥接命令", Toast.LENGTH_SHORT).show()
}
