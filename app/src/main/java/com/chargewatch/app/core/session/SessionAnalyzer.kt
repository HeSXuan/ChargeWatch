package com.chargewatch.app.core.session

import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.SamplePoint
import com.chargewatch.app.core.model.SessionMetrics
import com.chargewatch.app.core.power.PowerMath
import kotlin.math.abs

/**
 * 会话统计：把采样点转换为 95% 报告 / 整段会话的指标。
 * 纯 Kotlin，无 Android 依赖，便于自检。
 */
object SessionAnalyzer {

    private const val MAX_TEMP_VALID = 120.0
    private const val MIN_TEMP_VALID = -20.0
    private const val DEFAULT_MAX_GAP_MS = 180_000L

    /**
     * 计算一段区间的统计指标。
     *
     * @param samples 会话采样点（可包含区间外的点，内部会过滤）
     * @param startedAt 区间开始时间
     * @param endedAt 区间结束时间
     */
    fun analyze(
        samples: List<SamplePoint>,
        startedAt: Long,
        endedAt: Long,
        startLevel: Int,
        endLevel: Int,
        startCounterUAh: Long?,
        endCounterUAh: Long?,
        capacityMah: Double,
        startEnergyCounterNWh: Long? = null,
        endEnergyCounterNWh: Long? = null,
        maxGapMs: Long = DEFAULT_MAX_GAP_MS,
    ): SessionMetrics {
        val inRange = samples
            .filter { it.timestampMs in startedAt..endedAt }
            .sortedBy { it.timestampMs }
        val durationSec = ((endedAt - startedAt).coerceAtLeast(0L)) / 1000L

        // 功率为 0 的样本（充满/暂停）也保留，保证平均值真实
        val powerInSamples = inRange.filter { it.powerInW.isFinite() && it.powerInW >= 0.0 }
        val powerOutSamples = inRange.filter { it.powerOutW.isFinite() && it.powerOutW >= 0.0 }

        // 系统 ENERGY_COUNTER（nWh）比逐点 V×I 积分更准；部分机型不可用则回退
        val counterInWh = energyCounterWh(startEnergyCounterNWh, endEnergyCounterNWh)
        val integratedInWh = PowerMath.integrateEnergyWh(inRange, maxGapMs) { it.powerInW }
        val energyInWh = chooseEnergyWh(counterInWh, integratedInWh)
        val energyOutWh = PowerMath.integrateEnergyWh(inRange, maxGapMs) { it.powerOutW }

        val avgIn = if (counterInWh != null && energyInWh == counterInWh && durationSec >= 10) {
            counterInWh * 3600.0 / durationSec
        } else {
            averagePower(
                samples = inRange,
                selector = { it.powerInW },
                energyWh = integratedInWh,
                durationSec = durationSec,
                maxGapMs = maxGapMs,
            )
        }
        val avgOut = averagePower(
            samples = inRange,
            selector = { it.powerOutW },
            energyWh = energyOutWh,
            durationSec = durationSec,
            maxGapMs = maxGapMs,
        )

        val temps = inRange.map { it.tempC }
            .filter { it.isFinite() && it in MIN_TEMP_VALID..MAX_TEMP_VALID }

        val effectiveEndCounter = endCounterUAh ?: inRange.lastOrNull()?.chargeCounterUAh
        val (chargedMah, estimated) = PowerMath.estimateChargedMah(
            startCounterUAh = startCounterUAh,
            endCounterUAh = effectiveEndCounter,
            startLevel = startLevel,
            endLevel = endLevel,
            capacityMah = capacityMah,
        )

        return SessionMetrics(
            durationSec = durationSec,
            startLevel = startLevel,
            endLevel = endLevel,
            avgInputW = avgIn,
            peakInputW = PowerMath.peakPowerW(powerInSamples) { it.powerInW },
            avgOutputW = avgOut,
            peakOutputW = PowerMath.peakPowerW(powerOutSamples) { it.powerOutW },
            chargedMah = chargedMah,
            chargedMahEstimated = estimated,
            energyInWh = energyInWh.takeIf { it > 0.0 },
            energyOutWh = energyOutWh.takeIf { it > 0.0 },
            efficiencyPct = PowerMath.efficiencyPct(energyInWh, energyOutWh),
            maxTempC = temps.maxOrNull(),
            avgTempC = temps.takeIf { it.isNotEmpty() }?.average(),
            sampleCount = inRange.size,
        )
    }

    /**
     * 95% 报告：统计到首次达到目标电量的时刻。
     * 若会话开始时已达到目标，则用起点后第一个样本作为目标点。
     */
    fun targetMetrics(
        session: ChargingSession,
        capacityMah: Double,
        endEnergyCounterNWh: Long? = null,
    ): SessionMetrics? {
        val reachedAt = session.targetReachedAt ?: return null
        val targetSamples = session.samples.filter { it.timestampMs <= reachedAt }
        val endLevel = session.targetSnapshot?.level
            ?: targetSamples.lastOrNull()?.level
            ?: session.targetLevel
        val endCounter = session.targetSnapshot?.chargeCounterUAh
            ?: targetSamples.lastOrNull()?.chargeCounterUAh
        val effectiveEnd = if (reachedAt > session.startedAt) reachedAt else {
            // 开始时已达标：用第一个采样点时间，避免出现 0 秒区间
            targetSamples.firstOrNull()?.timestampMs ?: session.startedAt
        }
        return analyze(
            samples = targetSamples,
            startedAt = session.startedAt,
            endedAt = effectiveEnd,
            startLevel = session.startLevel,
            endLevel = endLevel,
            startCounterUAh = session.startChargeCounterUAh,
            endCounterUAh = endCounter,
            capacityMah = capacityMah,
            startEnergyCounterNWh = session.startEnergyCounterNWh,
            endEnergyCounterNWh = endEnergyCounterNWh,
        )
    }

    /** 整段会话（插上到拔下）的统计。 */
    fun finalMetrics(session: ChargingSession, capacityMah: Double): SessionMetrics? {
        val endedAt = session.endedAt ?: session.samples.lastOrNull()?.timestampMs ?: return null
        val endLevel = session.endLevel
            .takeIf { it > 0 }
            ?: session.samples.lastOrNull()?.level
            ?: session.startLevel
        val endCounter = session.endChargeCounterUAh
            ?: session.samples.lastOrNull()?.chargeCounterUAh
        return analyze(
            samples = session.samples,
            startedAt = session.startedAt,
            endedAt = endedAt,
            startLevel = session.startLevel,
            endLevel = endLevel,
            startCounterUAh = session.startChargeCounterUAh,
            endCounterUAh = endCounter,
            capacityMah = capacityMah,
            startEnergyCounterNWh = session.startEnergyCounterNWh,
            endEnergyCounterNWh = session.endEnergyCounterNWh,
        )
    }

    /** ENERGY_COUNTER 差值（nWh → Wh），不可用时返回 null。 */
    private fun energyCounterWh(startNWh: Long?, endNWh: Long?): Double? {
        if (startNWh == null || endNWh == null) return null
        if (startNWh <= 0L || endNWh <= startNWh) return null
        val delta = endNWh - startNWh
        if (delta !in 1..100_000_000_000L) return null // 手机单次最多约 100Wh
        return delta / 1_000_000_000.0
    }

    /** 能量计与 V×I 积分互相校验，单位异常时回退积分值。 */
    private fun chooseEnergyWh(counterWh: Double?, integratedWh: Double): Double {
        if (counterWh == null || counterWh <= 0.0) return integratedWh
        if (integratedWh <= 0.0) return counterWh
        val ratio = counterWh / integratedWh
        return if (ratio in 0.2..5.0) counterWh else integratedWh
    }

    /**
     * 计算平均值：优先用能量 / 时间，样本覆盖时间太短时退化为算术平均。
     * 这样即使设备休眠造成采样缺口，也不会把平均值算得过低。
     */
    private fun averagePower(
        samples: List<SamplePoint>,
        selector: (SamplePoint) -> Double,
        energyWh: Double,
        durationSec: Long,
        maxGapMs: Long,
    ): Double? {
        if (samples.size < 2) {
            return PowerMath.averagePowerW(samples, selector)
        }
        if (durationSec >= 10 && energyWh > 0.0) {
            val coveredMs = samples.zipWithNext().sumOf { (a, b) ->
                val dt = b.timestampMs - a.timestampMs
                if (dt in 1..maxGapMs) dt else 0L
            }
            val durationMs = durationSec * 1000L
            if (durationMs > 0 && coveredMs.toDouble() / durationMs >= 0.2) {
                return energyWh * 3600.0 / durationSec
            }
        }
        return PowerMath.averagePowerW(samples, selector)
    }

    /** 会话平均充电功率评级文案。 */
    fun chargingRating(avgOutputW: Double?): String {
        val w = avgOutputW ?: return "数据不足"
        return when {
            w < 5.0 -> "慢速"
            w < 10.0 -> "标准"
            w < 18.0 -> "良好"
            w < 30.0 -> "快速"
            w < 50.0 -> "超级快充"
            else -> "极速"
        }
    }

    /** 统计最近样本的温升（最高温 - 起始温）。 */
    fun temperatureRise(samples: List<SamplePoint>): Double? {
        if (samples.size < 2) return null
        val first = samples.first { it.tempC.isFinite() && it.tempC > 0.0 }.tempC
        val max = samples.map { it.tempC }.filter { it.isFinite() && it > 0.0 }.maxOrNull() ?: return null
        return (max - first).takeIf { abs(it) < 100.0 }
    }
}
