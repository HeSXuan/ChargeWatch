package com.chargewatch.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.theme.ElectricGreen

@Composable
fun SetupDialog(
    container: AppContainer,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var notificationGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationGranted = granted }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("把后台监测准备好") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "建议完成以下设置，确保锁屏后也能连续记录充电数据：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                SetupStep(
                    number = "1",
                    title = "通知权限",
                    subtitle = if (notificationGranted) {
                        "已授予，前台服务通知和 95% 报告可正常显示"
                    } else {
                        "Android 13+ 需要授予通知权限才能看到报告提醒"
                    },
                    done = notificationGranted,
                ) {
                    if (!notificationGranted) {
                        OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }) { Text("授权通知") }
                    }
                }
                SetupStep(
                    number = "2",
                    title = "忽略电池优化",
                    subtitle = "防止 MIUI 在锁屏后冻结后台记录（推荐）",
                    done = isIgnoringBatteryOptimizations(context),
                ) {
                    OutlinedButton(onClick = { openBatteryOptimizationSettings(context) }) {
                        Text("去设置")
                    }
                }
                SetupStep(
                    number = "3",
                    title = "MIUI 自启动 / 无限制",
                    subtitle = "应用信息 → 省电策略设为「无限制」，并允许自启动",
                    done = false,
                ) {
                    Row {
                        OutlinedButton(onClick = { openMiuiAutostart(context) }) {
                            Text("自启动")
                        }
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = { openAppDetails(context) }) {
                            Text("应用信息")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "监测服务启动后会显示一条低优先级常驻通知，这是 Android 前台服务的系统要求。所有数据仅保存在本机。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                container.settings.markSetupDone()
                container.settings.setServiceEnabled(true)
                container.startMonitoring()
                onDone()
            }) {
                Text("开始使用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("稍后") }
        },
    )
}

@Composable
private fun SetupStep(
    number: String,
    title: String,
    subtitle: String,
    done: Boolean,
    action: @Composable () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .size(24.dp)
                .background(
                    color = if (done) ElectricGreen.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (done) "✓" else number,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (done) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

fun hasNotificationPermission(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
}
