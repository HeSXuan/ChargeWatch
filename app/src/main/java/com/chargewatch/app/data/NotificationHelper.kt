package com.chargewatch.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.chargewatch.app.MainActivity
import com.chargewatch.app.R
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.service.ChargeMonitorService
import kotlin.math.abs

/** 通知渠道与通知构建。 */
class NotificationHelper(private val context: Context) {

    fun createChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            "充放电监测",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "常驻通知，实时显示充电/放电功率、电量与使用时长"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        val reports = NotificationChannel(
            CHANNEL_REPORT,
            "95% 充电报告",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "电量达到目标时生成充电报告并提醒"
        }
        val alerts = NotificationChannel(
            CHANNEL_ALERT,
            "温度与异常提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "电池温度过高时提醒"
            enableVibration(true)
        }
        manager.createNotificationChannels(listOf(monitor, reports, alerts))
    }

    fun buildOngoing(
        snapshot: BatterySnapshot?,
        session: ChargingSession?,
        dischargeSession: DischargeSession?,
        settings: AppSettings,
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            context,
            11,
            Intent(context, ChargeMonitorService::class.java).apply {
                action = ChargeMonitorService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title: String
        val text: String
        val bigText: String
        if (snapshot == null) {
            title = "充电监测启动中"
            text = "正在读取电池数据…"
            bigText = text
        } else if (snapshot.isPlugged) {
            val target = session?.targetLevel ?: settings.targetLevel
            val reached = session?.targetReachedAt != null
            title = if (reached) {
                "已达到 ${target}% · 报告已保存"
            } else {
                "${Fmt.plugLabel(snapshot.plugType)} · 输出 ${Fmt.wattsWithUnit(snapshot.powerOutW)}"
            }
            text = buildString {
                append("${snapshot.level}%")
                if (snapshot.powerInW > 0.0) append(" · 输入 ${Fmt.wattsWithUnit(snapshot.powerInW)}")
                if (snapshot.tempC > 0.0) append(" · ${Fmt.tempWithUnit(snapshot.tempC)}")
                append(" · 目标 $target%")
            }
            bigText = buildString {
                append("电池输入：${Fmt.wattsWithUnit(snapshot.powerInW)}\n")
                append("充电器输出：${Fmt.wattsWithUnit(snapshot.powerOutW)}（${Fmt.sourceLabel(snapshot.powerOutSource)}）\n")
                append("电压 ${Fmt.voltageWithUnit(snapshot.voltageV)} / 电流 ${Fmt.currentWithUnit(snapshot.currentA)}\n")
                append("电量 ${snapshot.level}% · 温度 ${Fmt.tempWithUnit(snapshot.tempC)}")
                if (session != null) {
                    append("\n本次已充 ${Fmt.duration((System.currentTimeMillis() - session.startedAt) / 1000)}")
                }
            }
        } else if (dischargeSession != null) {
            val usedSec = ((System.currentTimeMillis() - dischargeSession.startedAt) / 1000).coerceAtLeast(0)
            val drop = (dischargeSession.startLevel - snapshot.level).coerceAtLeast(0)
            title = "使用记录中 · ${snapshot.level}%"
            text = "${dischargeSession.startLevel}% → ${snapshot.level}% · 已用 ${Fmt.duration(usedSec)} · 放电 ${Fmt.wattsWithUnit(abs(snapshot.powerInW))}"
            bigText = buildString {
                append("本次使用：${dischargeSession.startLevel}% → ${snapshot.level}%（已下降 $drop%）\n")
                append("已用时长：${Fmt.duration(usedSec)}\n")
                append("当前放电功率：${Fmt.wattsWithUnit(abs(snapshot.powerInW))}\n")
                append("电池温度：${Fmt.tempWithUnit(snapshot.tempC)}")
            }
        } else {
            title = "等待接入充电器"
            text = "电量 ${snapshot.level}% · 插入充电器后自动记录"
            bigText = "监测服务运行中。拔掉充电器会自动记录本次使用；接入充电器后自动记录充电，达到 ${settings.targetLevel}% 时生成报告。"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setColor(0xFF35E08F.toInt())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (snapshot?.isPlugged == false && dischargeSession != null) {
            val finishIntent = PendingIntent.getService(
                context,
                15,
                Intent(context, ChargeMonitorService::class.java).apply {
                    action = ChargeMonitorService.ACTION_FINISH_DISCHARGE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "结束本次使用记录", finishIntent)
        }
        builder.addAction(0, "停止监测", stopIntent)
        return builder.build()
    }

    fun notifyReport(session: ChargingSession) {
        if (!areNotificationsEnabled()) return
        val metrics = session.targetMetrics ?: session.primaryMetrics
        val openIntent = PendingIntent.getActivity(
            context,
            12,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_SESSION_ID, session.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = buildString {
            append("用时 ${Fmt.duration(session.targetDurationSec)}")
            metrics?.avgOutputW?.let { append(" · 平均输出 ${Fmt.wattsWithUnit(it)}") }
            metrics?.chargedMah?.let { append(" · 充入 ${Fmt.mahWithUnit(it)}") }
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_REPORT)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle("${session.targetLevel}% 充电报告已生成")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setColor(0xFF35E08F.toInt())
            .build()
        notificationManager().notify(REPORT_NOTIFICATION_ID, notification)
    }

    fun notifyTemperature(tempC: Double, thresholdC: Double) {
        if (!areNotificationsEnabled()) return
        val openIntent = PendingIntent.getActivity(
            context,
            13,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle("电池温度偏高 ${Fmt.tempWithUnit(tempC)}")
            .setContentText("已超过提醒阈值 ${Fmt.tempWithUnit(thresholdC)}，建议暂停充电或改善散热。")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("当前电池温度 ${Fmt.tempWithUnit(tempC)}，超过提醒阈值 ${Fmt.tempWithUnit(thresholdC)}。建议暂停充电、移除保护壳或改善散热。")
            )
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .build()
        notificationManager().notify(TEMP_NOTIFICATION_ID, notification)
    }

    fun cancelReport() {
        notificationManager().cancel(REPORT_NOTIFICATION_ID)
    }

    private fun areNotificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun notificationManager(): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        const val CHANNEL_MONITOR = "charge_monitor"
        const val CHANNEL_REPORT = "charge_report"
        const val CHANNEL_ALERT = "charge_alert"
        const val ONGOING_NOTIFICATION_ID = 1001
        const val REPORT_NOTIFICATION_ID = 1002
        const val TEMP_NOTIFICATION_ID = 1003
    }
}
