package com.chargewatch.app.ui.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.AppIcons
import com.chargewatch.app.ui.components.SectionCard
import com.chargewatch.app.ui.theme.Amber
import com.chargewatch.app.ui.theme.Dimens
import com.chargewatch.app.ui.theme.ElectricCyan
import com.chargewatch.app.ui.theme.ElectricGreen

@Composable
fun GuideScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val settings = container.settings.current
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
                text = "原理与后台指南",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = Dimens.screenPadding, end = Dimens.screenPadding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
        ) {
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            AppIcons.Bolt,
                            contentDescription = null,
                            tint = ElectricGreen,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "两个功率分别是什么？",
                            modifier = Modifier.padding(start = 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GuideLine(
                        "输入功率",
                        "电池端实测：电池电压 × 电池电流。来自系统 BatteryManager 与电池广播，所有机型都可读取，单位 W。",
                        ElectricGreen,
                    )
                    GuideLine(
                        "输出功率",
                        "充电器端：优先读取充电器 sysfs 节点（无 root 可读时）；读不到时用「电池输入功率 + 系统负载」估算，界面会标注“估算”。",
                        ElectricCyan,
                    )
                    GuideLine(
                        "为什么不能直接读充电器",
                        "Android 的公开 API 不暴露 USB PD / 快充协议的实际输出功率。未 root 时 /sys/class/power_supply 多数被 SELinux 拒绝，因此只能做测量 + 合理估算。",
                        Amber,
                    )
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "怎样让估算更准？",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "1. 拔掉充电器，在设置页运行「校准 60 秒」，得到当前使用强度下的系统负载。\n" +
                            "2. 亮屏、游戏、热点等高负载场景会抬高系统功耗；可分别在常用场景下校准。\n" +
                            "3. 当前系统负载：${Fmt.wattsWithUnit(settings.systemLoadW)}（可在设置中手动调整）。\n" +
                            "4. 充电器输出 = 电池输入 + 系统负载；因此输出功率一般略高于输入功率。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "小米 / MIUI / HyperOS 保活清单",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "MIUI 的省电策略较激进，建议完成以下设置，确保锁屏后仍能连续记录：\n\n" +
                            "① 应用信息 → 省电策略 → 选择「无限制」；\n" +
                            "② 应用信息 → 自启动 → 允许；\n" +
                            "③ 最近任务卡片下拉 → 锁定应用；\n" +
                            "④ 通知管理 → 允许通知（Android 13+ 需授予通知权限）；\n" +
                            "⑤ 电池优化 → 不优化 / 无限制；\n" +
                            "⑥ 如安装了「省电模式」或「超级省电」，充电记录期间请关闭。\n\n" +
                            "系统升级后这些入口名称可能略有变化。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { openMiuiAutostart(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("打开自启动设置") }
                        OutlinedButton(
                            onClick = { openAppDetails(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("应用信息") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { openBatteryOptimizationSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("电池优化") }
                        OutlinedButton(
                            onClick = { openNotificationSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("通知设置") }
                    }
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "数据与隐私",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "· 应用不申请网络权限，全部数据保存在本机应用私有目录。\n" +
                            "· 不读取通讯录、位置、照片等隐私数据。\n" +
                            "· 不修改充电电压/电流，不会影响手机充电安全。\n" +
                            "· 卸载应用会同时删除本地记录，重要数据请先导出 CSV。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                SectionCard {
                    Text(
                        text = "关于精度",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "电池电压/电流来自系统电量计，通常误差在可接受范围；但不同厂商的电流采样频率、符号约定、温度补偿不同，峰值功率可能瞬时跳变。建议关注趋势与平均值，而不是单个瞬时值。需要绝对精度时，请使用 USB 功率计等专业仪表。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("我知道了") }
            }
        }
    }
}

@Composable
private fun GuideLine(title: String, text: String, color: androidx.compose.ui.graphics.Color) {
    Row(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = "●",
            color = color,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 1.dp),
        )
        Column(Modifier.padding(start = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
