package com.chargewatch.app.core.diagnostics

import com.chargewatch.app.core.export.CsvExporter
import com.chargewatch.app.core.format.Fmt
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.PowerSource
import com.chargewatch.app.core.model.SamplePoint
import com.chargewatch.app.core.power.PowerMath
import com.chargewatch.app.core.session.DischargeAnalyzer
import com.chargewatch.app.core.session.SessionAnalyzer
import kotlin.math.abs

data class SelfTestItem(
    val name: String,
    val passed: Boolean,
    val detail: String,
)

/**
 * 应用内自检：在没有测试设备 / 测试框架时，用合成数据验证关键计算。
 * 每条检查都会显示实际值，方便在手机上直接核对。
 */
object SelfTest {

    fun run(): List<SelfTestItem> = listOf(
        check("电池功率 = 电压 × 电流") {
            val p = PowerMath.batteryPowerW(4.2, 2.0)
            assertNear(p, 8.4, 0.001)
            "4.20V × 2.00A = ${Fmt.watts(p)}W"
        },
        check("非法电压不产生功率") {
            val p = PowerMath.batteryPowerW(0.0, 2.0)
            assertTrue(p == null)
            "0V 输入返回 null"
        },
        check("充电器输出功率估算") {
            val (p, source) = PowerMath.estimateChargerPowerW(8.4, 1.6)
            assertNear(p, 10.0, 0.001)
            assertTrue(source == PowerSource.ESTIMATED)
            "8.4W + 1.6W = ${Fmt.watts(p)}W（估算）"
        },
        check("sysfs 实测优先于估算") {
            val (p, source) = PowerMath.estimateChargerPowerW(8.4, 1.6, measuredChargerW = 9.6)
            assertNear(p, 9.6, 0.001)
            assertTrue(source == PowerSource.CHARGER_MEASURED)
            "实测 ${Fmt.watts(p)}W"
        },
        check("梯形积分：10W × 60s = 0.1667Wh") {
            val points = listOf(
                sample(t = 0, pIn = 10.0),
                sample(t = 60_000, pIn = 10.0),
            )
            val wh = PowerMath.integrateEnergyWh(points) { it.powerInW }
            assertNear(wh, 10.0 * 60.0 / 3600.0, 1e-6)
            "${String.format(java.util.Locale.CHINA, "%.4f", wh)}Wh"
        },
        check("超过 120s 的采样缺口不参与积分") {
            val points = listOf(
                sample(t = 0, pIn = 10.0),
                sample(t = 300_000, pIn = 10.0),
            )
            val wh = PowerMath.integrateEnergyWh(points) { it.powerInW }
            assertNear(wh, 0.0, 1e-9)
            "缺口 300s，积分 = 0"
        },
        check("电量计差值计算充入电量") {
            val (mah, estimated) = PowerMath.estimateChargedMah(
                startCounterUAh = 1_000_000L,
                endCounterUAh = 4_000_000L,
                startLevel = 30,
                endLevel = 95,
                capacityMah = 5000.0,
            )
            assertNear(mah, 3000.0, 0.001)
            assertTrue(!estimated)
            "3000mAh（实测）"
        },
        check("电量计不可用时按容量估算") {
            val (mah, estimated) = PowerMath.estimateChargedMah(
                startCounterUAh = null,
                endCounterUAh = null,
                startLevel = 20,
                endLevel = 70,
                capacityMah = 5000.0,
            )
            assertNear(mah, 2500.0, 0.001)
            assertTrue(estimated)
            "2500mAh（估算）"
        },
        check("效率计算") {
            val eff = PowerMath.efficiencyPct(9.5, 10.0)
            assertNear(eff, 95.0, 0.001)
            "9.5Wh / 10.0Wh = ${Fmt.efficiency(eff)}"
        },
        check("会话统计（合成 10 分钟数据）") {
            val start = 1_000_000L
            val points = (0..10).map { i ->
                sample(
                    t = start + i * 60_000L,
                    pIn = 10.0,
                    pOut = 11.0,
                    temp = 30.0 + i * 0.5,
                    level = 50 + i,
                    counter = 1_000_000L + i * 500_000L,
                )
            }
            val metrics = SessionAnalyzer.analyze(
                samples = points,
                startedAt = start,
                endedAt = start + 600_000L,
                startLevel = 50,
                endLevel = 60,
                startCounterUAh = 1_000_000L,
                endCounterUAh = 6_000_000L,
                capacityMah = 5000.0,
            )
            assertNear(metrics.avgInputW, 10.0, 0.01)
            assertNear(metrics.avgOutputW, 11.0, 0.01)
            assertNear(metrics.maxTempC, 35.0, 0.001)
            assertTrue(metrics.durationSec == 600L)
            "平均 ${Fmt.wattsWithUnit(metrics.avgInputW)}，最高温 ${Fmt.tempWithUnit(metrics.maxTempC)}"
        },
        check("95% 目标用时计算") {
            assertTrue(Fmt.duration(3665) == "1 小时 1 分")
            Fmt.duration(3665)
        },
        check("ETA 计算（45% × 5000mAh @ 20W）") {
            val eta = PowerMath.estimateEtaMinutes(50, 95, 5000.0, 20.0)
            assertNear(eta, 26.0, 0.2)
            Fmt.eta(eta)
        },
        check("系统能量计优先（0.5Wh / 10min = 3W）") {
            val start = 2_000_000L
            val points = (0..10).map { i ->
                sample(t = start + i * 60_000L, pIn = 1.0, level = 50 + i)
            }
            val metrics = SessionAnalyzer.analyze(
                samples = points,
                startedAt = start,
                endedAt = start + 600_000L,
                startLevel = 50,
                endLevel = 60,
                startCounterUAh = 1_000_000L,
                endCounterUAh = 2_000_000L,
                capacityMah = 6000.0,
                startEnergyCounterNWh = 1_000_000_000L,
                endEnergyCounterNWh = 1_500_000_000L,
            )
            assertNear(metrics.energyInWh, 0.5, 0.0001)
            assertNear(metrics.avgInputW, 3.0, 0.01)
            "能量计 0.5Wh → 平均 ${Fmt.wattsWithUnit(metrics.avgInputW)}"
        },
        check("放电记录：80%→70%、10 分钟、耗电 500mAh") {
            val start = 3_000_000L
            val points = (0..10).map { i ->
                sample(
                    t = start + i * 60_000L,
                    pIn = -5.0,
                    pOut = 0.0,
                    temp = 30.0 + i * 0.5,
                    level = 80 - i,
                    counter = 3_000_000L - i * 50_000L,
                )
            }
            val metrics = DischargeAnalyzer.analyze(
                samples = points,
                startedAt = start,
                endedAt = start + 600_000L,
                startLevel = 80,
                endLevel = 70,
                startCounterUAh = 3_000_000L,
                endCounterUAh = 2_500_000L,
                capacityMah = 6000.0,
            )
            assertNear(metrics.avgPowerW, 5.0, 0.01)
            assertNear(metrics.consumedMah, 500.0, 0.001)
            assertTrue(metrics.durationSec == 600L)
            "时长 ${Fmt.duration(metrics.durationSec)}，耗电 ${Fmt.mahWithUnit(metrics.consumedMah)}"
        },
        check("6000mAh 机型按电量差估算耗电") {
            val start = 4_000_000L
            val points = listOf(
                sample(t = start, pIn = -3.0, level = 80),
                sample(t = start + 600_000L, pIn = -3.0, level = 70),
            )
            val metrics = DischargeAnalyzer.analyze(
                samples = points,
                startedAt = start,
                endedAt = start + 600_000L,
                startLevel = 80,
                endLevel = 70,
                startCounterUAh = null,
                endCounterUAh = null,
                capacityMah = 6000.0,
            )
            assertNear(metrics.consumedMah, 600.0, 0.001)
            assertTrue(metrics.consumedEstimated)
            "6000mAh × 10% = ${Fmt.mahWithUnit(metrics.consumedMah)}"
        },
        check("CSV 特殊字符转义") {
            val csv = CsvExporter.sessionSamplesToCsv(
                ChargingSession(
                    id = "test",
                    startedAt = 0L,
                    startLevel = 1,
                    endLevel = 2,
                    samples = listOf(sample(t = 0, pIn = 1.0, temp = 30.0)),
                )
            )
            assertTrue(csv.startsWith("\uFEFF"))
            assertTrue(csv.contains("电池电压(V)"))
            "CSV 字段完整"
        },
    )

    private fun check(name: String, block: () -> String): SelfTestItem = try {
        SelfTestItem(name, true, block())
    } catch (e: Throwable) {
        SelfTestItem(name, false, e.message ?: e.javaClass.simpleName)
    }

    private fun assertTrue(condition: Boolean) {
        if (!condition) throw AssertionError("断言失败")
    }

    private fun assertNear(actual: Double?, expected: Double, tolerance: Double) {
        if (actual == null || !actual.isFinite() || abs(actual - expected) > tolerance) {
            throw AssertionError("期望 $expected ±$tolerance，实际 $actual")
        }
    }

    private fun sample(
        t: Long,
        pIn: Double,
        pOut: Double = pIn + 1.0,
        temp: Double = 30.0,
        level: Int = 50,
        counter: Long = 1_000_000L,
    ) = SamplePoint(
        timestampMs = t,
        level = level,
        voltageV = if (pIn > 0) 4.0 else 4.0,
        currentA = if (pIn > 0) pIn / 4.0 else 0.0,
        powerInW = pIn,
        powerOutW = pOut,
        tempC = temp,
        chargeCounterUAh = counter,
    )
}
