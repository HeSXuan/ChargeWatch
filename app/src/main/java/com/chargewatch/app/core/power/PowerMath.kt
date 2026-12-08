package com.chargewatch.app.core.power

import com.chargewatch.app.core.model.PowerSource
import com.chargewatch.app.core.model.SamplePoint
import kotlin.math.abs

/**
 * 纯计算工具：不依赖 Android，便于在设置页“自检”中直接验证。
 *
 * 无 root 情况下，安卓公开 API 只能可靠得到“电池侧”的电压与电流；
 * 充电器输出功率需要：
 *   1. sysfs 充电器节点可读时直接用实测值；
 *   2. 否则用 电池输入功率 + 系统负载 估算，并明确标注“估算”。
 */
object PowerMath {

    const val MIN_VALID_VOLTAGE = 0.5
    const val MAX_VALID_VOLTAGE = 60.0
    const val MAX_VALID_CURRENT = 30.0
    const val MAX_VALID_POWER = 300.0
    const val DEFAULT_SYSTEM_LOAD_W = 1.5
    const val DEFAULT_BATTERY_CAPACITY_MAH = 5000.0
    const val NOMINAL_CELL_VOLTAGE = 3.85

    /** 电池侧功率，流入电池为正。数据不合理时返回 null。 */
    fun batteryPowerW(voltageV: Double, currentA: Double): Double? {
        if (!voltageV.isFinite() || !currentA.isFinite()) return null
        if (voltageV < MIN_VALID_VOLTAGE || voltageV > MAX_VALID_VOLTAGE) return null
        if (abs(currentA) > MAX_VALID_CURRENT) return null
        val p = voltageV * currentA
        if (!p.isFinite() || abs(p) > MAX_VALID_POWER) return null
        return p
    }

    /**
     * 充电器输出功率。
     * 优先使用 sysfs 实测值；否则用 电池输入功率 + 系统负载 估算。
     */
    fun estimateChargerPowerW(
        powerInW: Double?,
        systemLoadW: Double,
        measuredChargerW: Double? = null,
    ): Pair<Double?, PowerSource> {
        if (measuredChargerW != null &&
            measuredChargerW.isFinite() &&
            measuredChargerW >= 0.0 &&
            measuredChargerW <= MAX_VALID_POWER
        ) {
            return measuredChargerW to PowerSource.CHARGER_MEASURED
        }
        if (powerInW == null || !powerInW.isFinite()) {
            return null to PowerSource.UNAVAILABLE
        }
        val load = systemLoadW.coerceIn(0.0, 20.0)
        val out = (powerInW + load).coerceIn(0.0, MAX_VALID_POWER)
        return out to PowerSource.ESTIMATED
    }

    /** 梯形积分计算能量，单位 Wh。时间缺口超过 [maxGapMs] 的区间会被跳过。 */
    fun integrateEnergyWh(
        samples: List<SamplePoint>,
        maxGapMs: Long = 120_000L,
        selector: (SamplePoint) -> Double,
    ): Double {
        if (samples.size < 2) return 0.0
        val sorted = samples.sortedBy { it.timestampMs }
        var energyWh = 0.0
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            val dt = b.timestampMs - a.timestampMs
            if (dt <= 0L || dt > maxGapMs) continue
            val p1 = selector(a)
            val p2 = selector(b)
            if (!p1.isFinite() || !p2.isFinite()) continue
            if (p1 < 0.0 || p2 < 0.0 || p1 > MAX_VALID_POWER || p2 > MAX_VALID_POWER) continue
            energyWh += (p1 + p2) / 2.0 * dt / 3_600_000.0
        }
        return energyWh
    }

    /** 有效功率样本的算术平均值。 */
    fun averagePowerW(samples: List<SamplePoint>, selector: (SamplePoint) -> Double): Double? {
        val values = samples.map(selector).filter {
            it.isFinite() && it >= 0.0 && it <= MAX_VALID_POWER
        }
        if (values.isEmpty()) return null
        return values.average()
    }

    fun peakPowerW(samples: List<SamplePoint>, selector: (SamplePoint) -> Double): Double? =
        samples.map(selector)
            .filter { it.isFinite() && it >= 0.0 && it <= MAX_VALID_POWER }
            .maxOrNull()

    /**
     * 根据电量计差值计算充入电量；不可用时用电量百分比 × 电池容量估算。
     * @return Pair(毫安时, 是否为估算值)
     */
    fun estimateChargedMah(
        startCounterUAh: Long?,
        endCounterUAh: Long?,
        startLevel: Int,
        endLevel: Int,
        capacityMah: Double,
    ): Pair<Double?, Boolean> {
        if (startCounterUAh != null && endCounterUAh != null &&
            startCounterUAh > 0L && endCounterUAh > startCounterUAh
        ) {
            val deltaUAh = endCounterUAh - startCounterUAh
            // 电量计跳变异常时（例如更换电池/满电重置）不使用
            if (deltaUAh in 1..100_000_000L) {
                return deltaUAh / 1000.0 to false
            }
        }
        val deltaLevel = (endLevel - startLevel).coerceAtLeast(0)
        if (capacityMah > 0.0 && deltaLevel > 0) {
            return capacityMah * deltaLevel / 100.0 to true
        }
        return null to true
    }

    /**
     * 预计达到目标电量所需分钟数。
     * 优先使用实测平均输入功率；数据不足时退化为电量增长速率。
     */
    fun estimateEtaMinutes(
        level: Int,
        targetLevel: Int,
        capacityMah: Double,
        avgInputW: Double?,
        voltageV: Double = NOMINAL_CELL_VOLTAGE,
    ): Double? {
        val remaining = targetLevel - level
        if (remaining <= 0) return 0.0
        if (capacityMah <= 0.0) return null
        val energyNeededWh = capacityMah / 1000.0 * voltageV * remaining / 100.0
        val power = avgInputW ?: return null
        if (!power.isFinite() || power <= 0.05) return null
        val hours = energyNeededWh / power
        if (hours.isNaN() || hours < 0.0 || hours > 24.0) return null
        return hours * 60.0
    }

    /** 用最近的电量变化速率估算 ETA（百分比/分钟）。 */
    fun etaFromLevelTrend(
        level: Int,
        targetLevel: Int,
        recentPercentPerMinute: Double?,
    ): Double? {
        val remaining = targetLevel - level
        if (remaining <= 0) return 0.0
        val rate = recentPercentPerMinute ?: return null
        if (!rate.isFinite() || rate <= 0.0) return null
        val minutes = remaining / rate
        if (minutes.isNaN() || minutes > 24 * 60) return null
        return minutes
    }

    /** 依据采样点计算每分钟充入的毫安时（使用电量计差值）。 */
    fun chargeRateMahPerMinute(samples: List<SamplePoint>, windowMs: Long = 5 * 60_000L): Double? {
        if (samples.size < 2) return null
        val sorted = samples.sortedBy { it.timestampMs }
        val last = sorted.last()
        val first = sorted.firstOrNull { it.timestampMs >= last.timestampMs - windowMs } ?: return null
        val c1 = first.chargeCounterUAh
        val c2 = last.chargeCounterUAh
        val dtMs = last.timestampMs - first.timestampMs
        if (c1 != null && c2 != null && c1 > 0 && c2 > c1 && dtMs >= 30_000L) {
            return (c2 - c1) / 1000.0 / (dtMs / 60_000.0)
        }
        return null
    }

    /** 电量变化速率（百分比/分钟），作为电量计不可用时的备用方案。 */
    fun levelTrendPercentPerMinute(samples: List<SamplePoint>, windowMs: Long = 10 * 60_000L): Double? {
        if (samples.size < 2) return null
        val sorted = samples.sortedBy { it.timestampMs }
        val last = sorted.last()
        val first = sorted.firstOrNull { it.timestampMs >= last.timestampMs - windowMs } ?: return null
        val dtMs = last.timestampMs - first.timestampMs
        if (dtMs < 60_000L) return null
        val delta = last.level - first.level
        if (delta <= 0) return null
        return delta / (dtMs / 60_000.0)
    }

    fun efficiencyPct(energyInWh: Double?, energyOutWh: Double?): Double? {
        if (energyInWh == null || energyOutWh == null) return null
        if (!energyInWh.isFinite() || !energyOutWh.isFinite()) return null
        if (energyInWh <= 0.0 || energyOutWh <= 0.0) return null
        val pct = energyInWh / energyOutWh * 100.0
        if (pct <= 0.0 || pct > 100.0) return null
        return pct
    }

    fun median(values: List<Double>): Double? {
        val valid = values.filter { it.isFinite() }.sorted()
        if (valid.isEmpty()) return null
        val mid = valid.size / 2
        return if (valid.size % 2 == 0) (valid[mid - 1] + valid[mid]) / 2.0 else valid[mid]
    }

    /** 充电档位描述，用于首页功率文案。 */
    fun powerTierLabel(powerW: Double?): String = when {
        powerW == null -> "未知"
        powerW <= 0.05 -> "未充电"
        powerW < 10.0 -> "慢充"
        powerW < 18.0 -> "标准充电"
        powerW < 30.0 -> "快充"
        powerW < 50.0 -> "超级快充"
        else -> "极速充电"
    }
}
