package com.chargewatch.app.core.session

import com.chargewatch.app.core.model.DischargeMetrics
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.core.model.SamplePoint
import com.chargewatch.app.core.power.PowerMath
import kotlin.math.abs

/** 放电 / 使用记录统计：从 A% 用到 B% 的时长、耗电与功率。 */
object DischargeAnalyzer {

    private const val MAX_TEMP_VALID = 120.0
    private const val MIN_TEMP_VALID = -20.0
    private const val MAX_GAP_MS = 300_000L // 5 分钟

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
    ): DischargeMetrics {
        val inRange = samples
            .filter { it.timestampMs in startedAt..endedAt }
            .sortedBy { it.timestampMs }
        val durationSec = ((endedAt - startedAt).coerceAtLeast(0L)) / 1000L

        val powerSamples = inRange.filter {
            it.powerInW.isFinite() && abs(it.powerInW) <= PowerMath.MAX_VALID_POWER
        }
        val counterWh = energyCounterWh(startEnergyCounterNWh, endEnergyCounterNWh)
        val integratedWh = PowerMath.integrateEnergyWh(inRange, MAX_GAP_MS) { abs(it.powerInW) }
        val energyWh = chooseEnergyWh(counterWh, integratedWh)
        val avgPower = if (counterWh != null && energyWh == counterWh && durationSec >= 10) {
            counterWh * 3600.0 / durationSec
        } else {
            averagePower(inRange, integratedWh, durationSec)
        }
        val peakPower = powerSamples.maxOfOrNull { abs(it.powerInW) }

        val temps = inRange.map { it.tempC }
            .filter { it.isFinite() && it in MIN_TEMP_VALID..MAX_TEMP_VALID }

        val effectiveEndCounter = endCounterUAh ?: inRange.lastOrNull()?.chargeCounterUAh
        val (consumedMah, estimated) = estimateConsumedMah(
            startCounterUAh = startCounterUAh,
            endCounterUAh = effectiveEndCounter,
            startLevel = startLevel,
            endLevel = endLevel,
            capacityMah = capacityMah,
        )

        return DischargeMetrics(
            durationSec = durationSec,
            startLevel = startLevel,
            endLevel = endLevel,
            avgPowerW = avgPower,
            peakPowerW = peakPower,
            consumedMah = consumedMah,
            consumedEstimated = estimated,
            energyWh = energyWh.takeIf { it > 0.0 },
            maxTempC = temps.maxOrNull(),
            avgTempC = temps.takeIf { it.isNotEmpty() }?.average(),
            sampleCount = inRange.size,
        )
    }

    fun metricsFor(session: DischargeSession, capacityMah: Double): DischargeMetrics? {
        val endedAt = session.endedAt ?: return null
        val endLevel = session.endLevel.takeIf { it >= 0 } ?: session.samples.lastOrNull()?.level ?: 0
        return analyze(
            samples = session.samples,
            startedAt = session.startedAt,
            endedAt = endedAt,
            startLevel = session.startLevel,
            endLevel = endLevel,
            startCounterUAh = session.startChargeCounterUAh,
            endCounterUAh = session.endChargeCounterUAh,
            capacityMah = capacityMah,
            startEnergyCounterNWh = session.startEnergyCounterNWh,
            endEnergyCounterNWh = session.endEnergyCounterNWh,
        )
    }

    /** ENERGY_COUNTER 差值（nWh → Wh）；放电时计数下降。 */
    private fun energyCounterWh(startNWh: Long?, endNWh: Long?): Double? {
        if (startNWh == null || endNWh == null) return null
        if (startNWh <= 0L || endNWh >= startNWh) return null
        val delta = startNWh - endNWh
        if (delta !in 1..100_000_000_000L) return null
        return delta / 1_000_000_000.0
    }

    private fun chooseEnergyWh(counterWh: Double?, integratedWh: Double): Double {
        if (counterWh == null || counterWh <= 0.0) return integratedWh
        if (integratedWh <= 0.0) return counterWh
        val ratio = counterWh / integratedWh
        return if (ratio in 0.2..5.0) counterWh else integratedWh
    }

    private fun averagePower(
        samples: List<SamplePoint>,
        energyWh: Double,
        durationSec: Long,
    ): Double? {
        if (samples.size < 2) {
            return samples.firstOrNull()?.let { abs(it.powerInW).takeIf { p -> p.isFinite() } }
        }
        if (durationSec >= 10 && energyWh > 0.0) {
            val coveredMs = samples.zipWithNext().sumOf { (a, b) ->
                val dt = b.timestampMs - a.timestampMs
                if (dt in 1..MAX_GAP_MS) dt else 0L
            }
            val durationMs = durationSec * 1000L
            if (durationMs > 0 && coveredMs.toDouble() / durationMs >= 0.2) {
                return energyWh * 3600.0 / durationSec
            }
        }
        val values = samples.map { abs(it.powerInW) }.filter {
            it.isFinite() && it <= PowerMath.MAX_VALID_POWER
        }
        return values.takeIf { it.isNotEmpty() }?.average()
    }

    private fun estimateConsumedMah(
        startCounterUAh: Long?,
        endCounterUAh: Long?,
        startLevel: Int,
        endLevel: Int,
        capacityMah: Double,
    ): Pair<Double?, Boolean> {
        if (startCounterUAh != null && endCounterUAh != null &&
            startCounterUAh > endCounterUAh
        ) {
            val delta = startCounterUAh - endCounterUAh
            if (delta in 1..100_000_000L) {
                return delta / 1000.0 to false
            }
        }
        val drop = (startLevel - endLevel).coerceAtLeast(0)
        if (capacityMah > 0.0 && drop > 0) {
            return capacityMah * drop / 100.0 to true
        }
        return null to true
    }
}
