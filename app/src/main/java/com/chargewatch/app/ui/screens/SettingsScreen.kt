package com.chargewatch.app.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chargewatch.app.BuildConfig
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ThemeMode
import com.chargewatch.app.data.AppContainer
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
import kotlin.math.abs

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenGuide: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSelfTest: () -> Unit,
    onOpenDeepMode: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val live by container.live.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showClearConfirm by remember { mutableStateOf(false) }
    var showCalibration by remember { mutableStateOf(false) }
    var capacityText by remember {
        mutableStateOf(settings.batteryCapacityMah.toInt().toString())
    }
    val batteryOptimized = remember { isIgnoringBatteryOptimizations(context) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
    ) {
        item {
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "监测、估算与后台运行",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "后台监测服务",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (live.serviceRunning) "运行中 · 每秒采集" else "未运行",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (live.serviceRunning) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (live.serviceRunning) {
                        OutlinedButton(onClick = { container.stopMonitoring() }) { Text("停止") }
                    } else {
                        Button(onClick = { container.startMonitoring() }) { Text("开启") }
                    }
                }
                if (!batteryOptimized) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "系统电池优化可能中断后台记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber,
                        )
                        TextButton(onClick = { openBatteryOptimizationSettings(context) }) {
                            Text("去设置")
                        }
                    }
                }
            }
        }

        item {
            SectionCard {
                Text(
                    text = "记录规则",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))
                SettingLabel("目标电量", "${settings.targetLevel}%")
                Slider(
                    value = settings.targetLevel.toFloat(),
                    onValueChange = { container.settings.setTargetLevel(it.toInt()) },
                    valueRange = 80f..100f,
                    steps = 19,
                )
                Text(
                    text = "电量首次达到该值时立即生成并保存报告。默认 95%。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                SettingLabel("采样间隔", "${settings.sampleIntervalSec} 秒")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 5, 10, 30).forEach { interval ->
                        FilterChip(
                            selected = settings.sampleIntervalSec == interval,
                            onClick = { container.settings.setSampleInterval(interval) },
                            label = { Text("${interval}s") },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                SettingLabel("温度提醒阈值", Fmt.tempWithUnit(settings.tempThresholdC))
                Slider(
                    value = settings.tempThresholdC.toFloat(),
                    onValueChange = { container.settings.setTempThreshold(it.toDouble()) },
                    valueRange = 35f..50f,
                    steps = 14,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                SwitchRow(
                    title = "保存未达标的充电记录",
                    subtitle = "未达到目标电量就拔掉充电器时，也保留已采集数据",
                    checked = settings.savePartialSessions,
                    onCheckedChange = { container.settings.setSavePartial(it) },
                )
            }
        }

        item {
            SectionCard {
                Text(
                    text = "使用记录（放电）",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "拔掉充电器后自动记录本次使用：从 A% 用到 B%、用了多久、耗了多少电；插上充电器自动结束。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "自动记录放电",
                    subtitle = "关闭后可在实时页手动开始/结束",
                    checked = settings.autoDischargeRecord,
                    onCheckedChange = { container.settings.setAutoDischargeRecord(it) },
                )
                Spacer(Modifier.height(8.dp))
                SettingLabel("放电采样间隔", "${settings.dischargeSampleIntervalSec} 秒")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30, 60, 120, 300).forEach { interval ->
                        FilterChip(
                            selected = settings.dischargeSampleIntervalSec == interval,
                            onClick = { container.settings.setDischargeSampleInterval(interval) },
                            label = { Text("${interval}s") },
                        )
                    }
                }
                Text(
                    text = "间隔越长越省电；使用时长与 A%→B% 不受影响，只是功率曲线采样更稀疏。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Text(
                    text = "功率估算",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "无 root 时，充电器输出功率 = 电池输入功率 + 系统负载。系统负载越接近实际，估算越准确。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                SettingLabel("系统负载", Fmt.wattsWithUnit(settings.systemLoadW))
                Slider(
                    value = settings.systemLoadW.toFloat(),
                    onValueChange = { container.settings.setSystemLoad(it.toDouble()) },
                    valueRange = 0.3f..6f,
                    steps = 56,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showCalibration = true },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("拔掉充电器校准 60 秒")
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "用放电记录自动学习系统负载",
                    subtitle = "每次 ≥10 分钟的放电记录结束后，用平均放电功率更新系统负载",
                    checked = settings.autoLearnSystemLoad,
                    onCheckedChange = { container.settings.setAutoLearnSystemLoad(it) },
                )
                Spacer(Modifier.height(12.dp))
                SettingLabel("电池标称容量", "mAh")
                OutlinedTextField(
                    value = capacityText,
                    onValueChange = { input ->
                        capacityText = input.filter { it.isDigit() }.take(5)
                        capacityText.toDoubleOrNull()?.let { container.settings.setBatteryCapacity(it) }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "15 Ultra 标称容量因版本为 5410/6000mAh；以充满时学习的实际容量为准。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                InfoRow("当前有效容量", Fmt.mahWithUnit(settings.effectiveCapacityMah))
                if (settings.learnedCapacityMah > 0.0) {
                    InfoRow("已学习满电容量", Fmt.mahWithUnit(settings.learnedCapacityMah))
                }
                SwitchRow(
                    title = "充满时自动学习实际容量",
                    subtitle = "100% 时用系统电量计反向校准，mAh 与 ETA 更准",
                    checked = settings.autoLearnCapacity,
                    onCheckedChange = { container.settings.setAutoLearnCapacity(it) },
                )
                if (settings.learnedCapacityMah > 0.0) {
                    TextButton(
                        onClick = { container.settings.resetLearnedCapacity() },
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("重置学习容量") }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                SwitchRow(
                    title = "读取 sysfs 诊断节点",
                    subtitle = "只读探测 /sys/class/power_supply；多数机型无权限，属正常",
                    checked = settings.sysfsEnabled,
                    onCheckedChange = { container.settings.setSysfsEnabled(it) },
                )
            }
        }

        item {
            SectionCard {
                Text(
                    text = "通知与后台",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    title = "95% 报告与温度提醒",
                    subtitle = "常驻监测通知不受此开关影响（系统要求前台服务必须显示）",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { container.settings.setNotificationsEnabled(it) },
                )
                SwitchRow(
                    title = "开机自动监测",
                    subtitle = "重启后自动恢复后台监测",
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = { container.settings.setAutoStartOnBoot(it) },
                )
                SwitchRow(
                    title = "监测页保持屏幕常亮",
                    subtitle = "仅在前台界面生效，锁屏记录不受影响",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { container.settings.setKeepScreenOn(it) },
                )
                SettingActionRow("后台运行指南（小米 / MIUI）", onOpenGuide)
                SettingActionRow("MIUI 自启动设置") { openMiuiAutostart(context) }
                SettingActionRow("应用通知设置") { openNotificationSettings(context) }
                SettingActionRow("忽略电池优化") { openBatteryOptimizationSettings(context) }
                SettingActionRow("重新查看初始设置") { onOpenSetup() }
            }
        }

        item {
            SectionCard {
                Text(
                    text = "外观",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.SYSTEM to "跟随系统",
                        ThemeMode.DARK to "深色",
                        ThemeMode.LIGHT to "浅色",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { container.settings.setThemeMode(mode) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        item {
            SectionCard {
                Text(
                    text = "数据与诊断",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                SettingActionRow("导出全部充电记录 CSV") {
                    scope.launch {
                        val sessions = container.repository.sessions.value
                        if (sessions.isEmpty()) {
                            Toast.makeText(context, "暂无可导出的充电记录", Toast.LENGTH_SHORT).show()
                        } else {
                            runCatching {
                                val file = withContext(Dispatchers.IO) {
                                    container.exporter.exportAllCsv(sessions)
                                }
                                container.exporter.shareCsv(file)
                            }.onFailure {
                                Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                SettingActionRow("导出全部使用记录 CSV") {
                    scope.launch {
                        val sessions = container.dischargeRepository.sessions.value
                        if (sessions.isEmpty()) {
                            Toast.makeText(context, "暂无可导出的使用记录", Toast.LENGTH_SHORT).show()
                        } else {
                            runCatching {
                                val file = withContext(Dispatchers.IO) {
                                    container.exporter.exportAllDischargeCsv(sessions)
                                }
                                container.exporter.shareCsv(file)
                            }.onFailure {
                                Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                SettingActionRow("ADB 深度模式（电脑桥接）", onOpenDeepMode)
                SettingActionRow("高级诊断（sysfs / 原始数据）", onOpenDiagnostics)
                SettingActionRow("计算逻辑自检", onOpenSelfTest)
                SettingActionRow("清空全部记录") { showClearConfirm = true }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    text = "数据仅保存在本机，不上传任何服务器。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                Text(
                    text = "关于 ChargeWatch",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "版本 ${BuildConfig.VERSION_NAME} · 免 root 充电功率 / 95% 报告 / 放电使用记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "采用 Android 原生 API：BatteryManager、ACTION_BATTERY_CHANGED、UsbManager；" +
                        "不请求网络权限；使用情况访问为可选，仅统计亮屏/解锁/前台应用时长；不修改系统充电策略。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    text = "免责声明：功率、效率为系统数据推算结果，可能与专业仪表存在偏差，仅供个人参考。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空全部记录？") },
            text = { Text("所有充电记录、95% 报告与放电/使用记录都将被删除，且无法恢复。建议先导出 CSV。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    container.repository.clearAll()
                    container.dischargeRepository.clearAll()
                    Toast.makeText(context, "已清空充放电全部记录", Toast.LENGTH_SHORT).show()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showCalibration) {
        CalibrationDialog(
            container = container,
            onDismiss = { showCalibration = false },
            onDone = { watts ->
                container.settings.setSystemLoad(watts)
                Toast.makeText(
                    context,
                    "校准完成：系统负载约 ${Fmt.wattsWithUnit(watts)}",
                    Toast.LENGTH_LONG,
                ).show()
                showCalibration = false
            },
        )
    }
}

@Composable
private fun SettingLabel(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = ElectricCyan,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingActionRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Icon(
            Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CalibrationDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onDone: (Double) -> Unit,
) {
    var progress by remember { mutableStateOf(0f) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val values = remember { mutableListOf<Double>() }
    var result by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(Unit) {
        running = true
        repeat(60) {
            val snapshot = container.live.state.value.snapshot
            if (snapshot != null && !snapshot.isPlugged && snapshot.powerInW.isFinite()) {
                values += abs(snapshot.powerInW)
            }
            progress = (it + 1) / 60f
            delay(1_000)
        }
        running = false
        val valid = values.filter { it in 0.05..20.0 }
        result = com.chargewatch.app.core.power.PowerMath.median(valid)
        if (result == null) {
            error = "未采集到有效数据，请确认已拔掉充电器后重试。"
        }
    }

    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text("校准系统负载") },
        text = {
            Column {
                Text(
                    text = "请拔掉充电器，保持当前使用状态约 60 秒。应用会用这段时间的放电功率中位数作为系统负载。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (running) "采集中… ${(progress * 100).toInt()}%" else "采集完成",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (result != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "测得系统负载约 ${Fmt.wattsWithUnit(result!!)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricGreen,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { result?.let(onDone) },
                enabled = result != null,
            ) { Text("使用该值") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (running) "取消" else "关闭") }
        },
    )
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

fun openBatteryOptimizationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
        Toast.makeText(context, "请手动将本应用设为“无限制”", Toast.LENGTH_LONG).show()
    }
}

fun openMiuiAutostart(context: Context) {
    val intent = Intent().apply {
        component = ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        )
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        openAppDetails(context)
        Toast.makeText(context, "未找到 MIUI 自启动页，请在应用信息中手动设置", Toast.LENGTH_LONG).show()
    }
}

fun openAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { context.startActivity(intent) }
}
