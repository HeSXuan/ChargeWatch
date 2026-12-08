package com.chargewatch.app.core.export

import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.core.model.SamplePoint

/**
 * CSV 导出（纯函数，便于自检）。
 * 使用 UTF-8 BOM + CRLF，保证 Excel / WPS 打开中文不乱码。
 */
object CsvExporter {

    private const val BOM = "\uFEFF"

    fun sessionsToCsv(sessions: List<ChargingSession>): String {
        val sb = StringBuilder(BOM)
        sb.append(
            "会话ID,开始时间,结束时间,开始电量%,结束电量%,目标电量%,是否达到目标," +
                "95%用时(秒),总用时(秒),平均输入功率(W),峰值输入功率(W),平均输出功率(W),峰值输出功率(W)," +
                "充入电量(mAh),电量是否为估算,输入能量(Wh),输出能量(Wh),估算效率(%),最高温度(°C),平均温度(°C)," +
                "采样点数,机型,备注\r\n"
        )
        sessions.sortedByDescending { it.startedAt }.forEach { s ->
            val m = s.primaryMetrics
            sb.append(csv(s.id)).append(',')
                .append(csv(Fmt.fullDateTime(s.startedAt))).append(',')
                .append(csv(s.endedAt?.let { Fmt.fullDateTime(it) } ?: "充电中")).append(',')
                .append(s.startLevel).append(',')
                .append(s.endLevel).append(',')
                .append(s.targetLevel).append(',')
                .append(if (s.isTargetReached) "是" else "否").append(',')
                .append(s.targetDurationSec ?: "").append(',')
                .append(s.totalDurationSec ?: "").append(',')
                .append(m?.avgInputW?.let { fmt(it) } ?: "").append(',')
                .append(m?.peakInputW?.let { fmt(it) } ?: "").append(',')
                .append(m?.avgOutputW?.let { fmt(it) } ?: "").append(',')
                .append(m?.peakOutputW?.let { fmt(it) } ?: "").append(',')
                .append(m?.chargedMah?.let { fmt(it) } ?: "").append(',')
                .append(if (m?.chargedMahEstimated == true) "估算" else "电量计实测").append(',')
                .append(m?.energyInWh?.let { fmt(it) } ?: "").append(',')
                .append(m?.energyOutWh?.let { fmt(it) } ?: "").append(',')
                .append(m?.efficiencyPct?.let { fmt(it) } ?: "").append(',')
                .append(m?.maxTempC?.let { fmt(it) } ?: "").append(',')
                .append(m?.avgTempC?.let { fmt(it) } ?: "").append(',')
                .append(m?.sampleCount ?: 0).append(',')
                .append(csv(s.deviceModel)).append(',')
                .append(csv(s.note)).append("\r\n")
        }
        return sb.toString()
    }

    fun sessionSamplesToCsv(session: ChargingSession): String {
        val sb = StringBuilder(BOM)
        sb.append("时间,时间戳(ms),电量%,电池电压(V),电池电流(A),电池输入功率(W),充电器输出功率(W),电池温度(°C)\r\n")
        session.samples.sortedBy { it.timestampMs }.forEach { p ->
            sb.append(csv(Fmt.fullDateTime(p.timestampMs))).append(',')
                .append(p.timestampMs).append(',')
                .append(p.level).append(',')
                .append(fmt(p.voltageV)).append(',')
                .append(fmt(p.currentA)).append(',')
                .append(fmt(p.powerInW)).append(',')
                .append(fmt(p.powerOutW)).append(',')
                .append(fmt(p.tempC)).append("\r\n")
        }
        return sb.toString()
    }

    fun samplesToCsv(points: List<SamplePoint>): String {
        val fake = ChargingSession(
            id = "live",
            startedAt = points.firstOrNull()?.timestampMs ?: 0L,
            startLevel = points.firstOrNull()?.level ?: 0,
            endLevel = points.lastOrNull()?.level ?: 0,
            samples = points,
        )
        return sessionSamplesToCsv(fake)
    }

    fun dischargeSessionsToCsv(sessions: List<DischargeSession>): String {
        val sb = StringBuilder(BOM)
        sb.append(
            "放电ID,开始时间,结束时间,开始电量%,结束电量%,使用时长(秒),平均放电功率(W),峰值放电功率(W)," +
                "耗电(mAh),耗电是否为估算,放电能量(Wh),最高温度(°C),平均温度(°C),采样点数,是否手动记录,机型,备注\r\n"
        )
        sessions.sortedByDescending { it.startedAt }.forEach { s ->
            val m = s.metrics
            sb.append(csv(s.id)).append(',')
                .append(csv(Fmt.fullDateTime(s.startedAt))).append(',')
                .append(csv(s.endedAt?.let { Fmt.fullDateTime(it) } ?: "记录中")).append(',')
                .append(s.startLevel).append(',')
                .append(s.endLevel).append(',')
                .append(s.durationSec ?: "").append(',')
                .append(m?.avgPowerW?.let { fmt(it) } ?: "").append(',')
                .append(m?.peakPowerW?.let { fmt(it) } ?: "").append(',')
                .append(m?.consumedMah?.let { fmt(it) } ?: "").append(',')
                .append(if (m?.consumedEstimated == true) "估算" else "电量计实测").append(',')
                .append(m?.energyWh?.let { fmt(it) } ?: "").append(',')
                .append(m?.maxTempC?.let { fmt(it) } ?: "").append(',')
                .append(m?.avgTempC?.let { fmt(it) } ?: "").append(',')
                .append(m?.sampleCount ?: 0).append(',')
                .append(if (s.manual) "手动" else "自动").append(',')
                .append(csv(s.deviceModel)).append(',')
                .append(csv(s.note)).append("\r\n")
        }
        return sb.toString()
    }

    fun dischargeSamplesToCsv(session: DischargeSession): String {
        val sb = StringBuilder(BOM)
        sb.append("时间,时间戳(ms),电量%,电池电压(V),电池电流(A),电池输入功率(W),充电器输出功率(W),电池温度(°C)\r\n")
        session.samples.sortedBy { it.timestampMs }.forEach { p ->
            sb.append(csv(Fmt.fullDateTime(p.timestampMs))).append(',')
                .append(p.timestampMs).append(',')
                .append(p.level).append(',')
                .append(fmt(p.voltageV)).append(',')
                .append(fmt(p.currentA)).append(',')
                .append(fmt(p.powerInW)).append(',')
                .append(fmt(p.powerOutW)).append(',')
                .append(fmt(p.tempC)).append("\r\n")
        }
        return sb.toString()
    }

    private fun fmt(value: Double): String = String.format(java.util.Locale.CHINA, "%.3f", value)

    private fun csv(value: String): String {
        if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            return "\"" + value.replace("\"", "\"\"") + "\""
        }
        return value
    }
}
