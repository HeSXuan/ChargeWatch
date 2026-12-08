package com.chargewatch.app.core.format

import com.chargewatch.app.core.model.ChargeState
import com.chargewatch.app.core.model.PlugType
import com.chargewatch.app.core.model.PowerSource
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** 统一的数值与时间格式化。全部使用中文习惯。 */
object Fmt {

    private val zone: ZoneId = ZoneId.systemDefault()
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
    private val fullFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
    private val fileFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.CHINA)

    fun watts(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.CHINA, "%.1f", value)

    fun wattsWithUnit(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else "${watts(value)} W"

    fun wattsValue(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else {
            if (value >= 100.0) String.format(Locale.CHINA, "%.0f", value)
            else String.format(Locale.CHINA, "%.1f", value)
        }

    fun voltage(value: Double?): String =
        if (value == null || !value.isFinite() || value <= 0.0) "—"
        else String.format(Locale.CHINA, "%.2f", value)

    fun voltageWithUnit(value: Double?): String = "${voltage(value)} V"

    fun current(value: Double?): String {
        if (value == null || !value.isFinite()) return "—"
        val abs = abs(value)
        return if (abs < 1.0) {
            String.format(Locale.CHINA, "%.0f", abs * 1000.0)
        } else {
            String.format(Locale.CHINA, "%.2f", abs)
        }
    }

    fun currentWithUnit(value: Double?): String {
        if (value == null || !value.isFinite()) return "—"
        val abs = abs(value)
        return if (abs < 1.0) {
            String.format(Locale.CHINA, "%.0f mA", abs * 1000.0)
        } else {
            String.format(Locale.CHINA, "%.2f A", abs)
        }
    }

    fun temp(value: Double?): String =
        if (value == null || !value.isFinite() || value <= -50.0 || value >= 150.0) "—"
        else String.format(Locale.CHINA, "%.1f", value)

    fun tempWithUnit(value: Double?): String = "${temp(value)} °C"

    fun mah(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.CHINA, "%.0f", value)

    fun mahWithUnit(value: Double?): String = "${mah(value)} mAh"

    fun wh(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.CHINA, "%.2f", value)

    fun whWithUnit(value: Double?): String = "${wh(value)} Wh"

    fun percent(value: Int?): String = if (value == null) "—" else "$value%"

    fun efficiency(value: Double?): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.CHINA, "%.1f%%", value)

    /** 例：45 秒 / 23 分 05 秒 / 1 小时 23 分 */
    fun duration(seconds: Long?): String {
        if (seconds == null) return "—"
        if (seconds < 0) return "—"
        if (seconds < 60) return "${seconds} 秒"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> if (m > 0) "$h 小时 $m 分" else "$h 小时"
            else -> if (s > 0) "$m 分 ${s.toString().padStart(2, '0')} 秒" else "$m 分"
        }
    }

    /** 例：1:23 / 23:05 */
    fun durationShort(seconds: Long?): String {
        if (seconds == null || seconds < 0) return "—"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.CHINA, "%02d:%02d", m, s)
    }

    /** 预计时间：约 18 分钟 / 约 1 小时 05 分 */
    fun eta(minutes: Double?): String {
        if (minutes == null || !minutes.isFinite() || minutes < 0) return "—"
        if (minutes <= 0.5) return "不到 1 分钟"
        val rounded = minutes.toLong().coerceAtLeast(1)
        return if (rounded < 60) "约 $rounded 分钟"
        else {
            val h = rounded / 60
            val m = rounded % 60
            if (m == 0L) "约 $h 小时" else "约 $h 小时 $m 分"
        }
    }

    fun clock(timestampMs: Long): String =
        timeFormatter.format(Instant.ofEpochMilli(timestampMs).atZone(zone))

    fun dateTime(timestampMs: Long): String =
        dateTimeFormatter.format(Instant.ofEpochMilli(timestampMs).atZone(zone))

    fun fullDateTime(timestampMs: Long): String =
        fullFormatter.format(Instant.ofEpochMilli(timestampMs).atZone(zone))

    fun fileTimestamp(timestampMs: Long): String =
        fileFormatter.format(Instant.ofEpochMilli(timestampMs).atZone(zone))

    /** 今天 16:02 / 昨天 09:12 / 11-03 21:40 */
    fun smartDateTime(timestampMs: Long): String {
        val dateTime = Instant.ofEpochMilli(timestampMs).atZone(zone)
        val date = dateTime.toLocalDate()
        val today = LocalDate.now(zone)
        return when {
            date == today -> "今天 ${clock(timestampMs)}"
            date == today.minusDays(1) -> "昨天 ${clock(timestampMs)}"
            date.year == today.year -> dateTimeFormatter.format(dateTime)
            else -> fullFormatter.format(dateTime)
        }
    }

    /** 旧 API 兼容用（部分系统组件需要）。 */
    @Suppress("unused")
    fun absoluteDateTime(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(timestampMs))

    fun stateLabel(state: ChargeState): String = when (state) {
        ChargeState.CHARGING -> "充电中"
        ChargeState.DISCHARGING -> "放电中"
        ChargeState.NOT_CHARGING -> "未充电"
        ChargeState.FULL -> "已充满"
        ChargeState.UNKNOWN -> "未知"
    }

    fun plugLabel(plug: PlugType): String = when (plug) {
        PlugType.NONE -> "电池供电"
        PlugType.AC -> "充电器"
        PlugType.USB -> "USB 供电"
        PlugType.WIRELESS -> "无线充电"
        PlugType.DOCK -> "底座充电"
        PlugType.OTHER -> "外部电源"
    }

    fun sourceLabel(source: PowerSource): String = when (source) {
        PowerSource.BATTERY_MEASURED -> "实测"
        PowerSource.CHARGER_MEASURED -> "实测"
        PowerSource.ESTIMATED -> "估算"
        PowerSource.UNAVAILABLE -> "—"
    }

    fun sourceDetail(source: PowerSource): String = when (source) {
        PowerSource.BATTERY_MEASURED -> "来自系统 BatteryManager 电池数据"
        PowerSource.CHARGER_MEASURED -> "来自 sysfs 充电器节点（无 root 可读）"
        PowerSource.ESTIMATED -> "电池输入功率 + 系统负载估算"
        PowerSource.UNAVAILABLE -> "无有效数据"
    }
}
