package com.chargewatch.app.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargeState
import com.chargewatch.app.core.model.PlugType
import com.chargewatch.app.core.model.PowerSource
import com.chargewatch.app.core.model.SysfsSnapshot
import com.chargewatch.app.core.power.PowerMath
import kotlin.math.abs

/**
 * 免 root 的电池遥测读取。
 *
 * 数据来源：
 * 1. ACTION_BATTERY_CHANGED 粘性广播：电压、温度、电量、状态、充电器类型、
 *    系统广播的最大充电电流/电压（部分机型可用于估算协商功率）；
 * 2. BatteryManager：实时电流、电量计、能量计；
 * 3. SysfsProbe：可选的 sysfs 只读探测（多数机型会被 SELinux 拒绝）。
 */
class BatteryReader(
    context: Context,
    private val settings: SettingsStore,
    private val sysfsProbe: SysfsProbe,
) {
    private val appContext = context.applicationContext

    // 小米 15 Ultra 等机型的瞬时电流噪声较大；做轻量 EMA 平滑，
    // 充电状态/插拔变化时立即重置，避免切换瞬间的滞后。
    private var emaCurrentA: Double? = null
    private var emaTempC: Double? = null
    private var lastState: ChargeState? = null
    private var lastPlug: PlugType? = null

    fun read(): BatterySnapshot {
        val now = System.currentTimeMillis()
        val sticky = try {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val bm = try {
            appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        } catch (_: Exception) {
            null
        }

        val level = readLevel(sticky, bm)
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pluggedInt = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        var plugType = mapPlugType(pluggedInt)
        var state = mapState(status)
        if (plugType == PlugType.NONE &&
            (state == ChargeState.CHARGING || state == ChargeState.FULL)
        ) {
            plugType = PlugType.OTHER
        }

        val voltageFromIntent = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
            ?.takeIf { it in 500..60_000 }
            ?.div(1000.0)
        val tempFromIntent = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
            ?.takeIf { it in -300..1200 }
            ?.div(10.0)

        val sysfs = if (settings.current.sysfsEnabled) {
            try {
                sysfsProbe.probe()
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        val voltage = voltageFromIntent
            ?: sysfs?.batteryVoltageV?.takeIf { it in PowerMath.MIN_VALID_VOLTAGE..PowerMath.MAX_VALID_VOLTAGE }
        val rawCurrent = readCurrentAmp(bm)
            ?: sysfs?.batteryCurrentA
        // 电流为 0 时尝试用 sysfs 电池电流补足（个别机型 BatteryManager 返回 0）
        val effectiveCurrent = if (rawCurrent == null || abs(rawCurrent) < 0.001) {
            sysfs?.batteryCurrentA ?: rawCurrent
        } else {
            rawCurrent
        }
        val current = smoothCurrent(normalizeCurrent(effectiveCurrent, state, plugType), state, plugType)
        val powerIn = if (voltage != null && current != null) {
            PowerMath.batteryPowerW(voltage, current)
        } else {
            null
        }

        val measuredChargerW = sysfs?.chargerPowerW?.takeIf {
            plugType != PlugType.NONE && it >= 0.0 && it <= PowerMath.MAX_VALID_POWER
        }
        val (powerOut, source) = if (plugType != PlugType.NONE) {
            PowerMath.estimateChargerPowerW(
                powerInW = powerIn,
                systemLoadW = settings.current.systemLoadW,
                measuredChargerW = measuredChargerW,
            )
        } else {
            null to PowerSource.UNAVAILABLE
        }

        val chargeCounter = readChargeCounter(bm)
        val energyCounter = readEnergyCounter(bm)

        val maxCurrentA = readMaxChargingCurrentA(sticky)
        val maxVoltageV = readMaxChargingVoltageV(sticky)
        val temp = tempFromIntent
            ?: sysfs?.nodes?.firstOrNull { it.path.endsWith("/battery/temp") }?.parsedValue
        val smoothedTemp = smoothTemp(temp)

        lastState = state
        lastPlug = plugType

        val health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0
        val technology = sticky?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        val cycleCount = readCycleCount(sticky)

        val powerManager = try {
            appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        } catch (_: Exception) {
            null
        }
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else {
            0
        }
        val thermalHeadroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { powerManager?.getThermalHeadroom(0) }.getOrNull()
        } else {
            null
        }

        // 充满时状态可能是 FULL，但电流仍可能为负；统一成“流入为正”的展示口径
        if (state == ChargeState.FULL && current != null && current < 0) {
            state = ChargeState.FULL
        }

        return BatterySnapshot(
            timestampMs = now,
            level = level,
            state = state,
            plugType = plugType,
            voltageV = voltage ?: 0.0,
            currentA = current ?: 0.0,
            powerInW = powerIn ?: 0.0,
            powerOutW = powerOut ?: 0.0,
            powerOutSource = source,
            tempC = smoothedTemp ?: 0.0,
            chargeCounterUAh = chargeCounter,
            energyCounterNWh = energyCounter,
            maxChargingCurrentA = maxCurrentA,
            maxChargingVoltageV = maxVoltageV,
            sysfs = sysfs,
            batteryHealth = health,
            technology = technology,
            cycleCount = cycleCount,
            thermalStatus = thermalStatus,
            thermalHeadroom = thermalHeadroom,
        )
    }

    private fun readLevel(intent: Intent?, bm: BatteryManager?): Int {
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                return (level * 100.0 / scale).toInt().coerceIn(0, 100)
            }
        }
        val capacity = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        } catch (_: Exception) {
            -1
        }
        return capacity.coerceIn(0, 100).takeIf { capacity >= 0 } ?: 0
    }

    private fun readCurrentAmp(bm: BatteryManager?): Double? {
        if (bm == null) return null
        val raw = try {
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        } catch (_: Exception) {
            Long.MIN_VALUE
        }
        if (raw != Long.MIN_VALUE && abs(raw) <= 40_000_000L) {
            return raw / 1_000_000.0
        }
        val avg = try {
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        } catch (_: Exception) {
            Long.MIN_VALUE
        }
        if (avg != Long.MIN_VALUE && abs(avg) <= 40_000_000L) {
            return avg / 1_000_000.0
        }
        return null
    }

    /**
     * 统一电流方向：流入电池为正，流出为负。
     * 安卓各厂商对 CURRENT_NOW 符号的定义并不一致，用充电状态纠正。
     */
    private fun normalizeCurrent(rawA: Double?, state: ChargeState, plug: PlugType): Double? {
        if (rawA == null || !rawA.isFinite()) return null
        if (abs(rawA) > PowerMath.MAX_VALID_CURRENT) return null
        return when (state) {
            ChargeState.CHARGING, ChargeState.FULL -> abs(rawA)
            ChargeState.DISCHARGING -> -abs(rawA)
            ChargeState.NOT_CHARGING -> if (plug != PlugType.NONE) abs(rawA) else -abs(rawA)
            ChargeState.UNKNOWN -> rawA
        }
    }

    private fun smoothCurrent(raw: Double?, state: ChargeState, plug: PlugType): Double? {
        if (raw == null || !raw.isFinite()) {
            emaCurrentA = null
            return null
        }
        val previous = emaCurrentA
        if (previous == null || state != lastState || plug != lastPlug) {
            emaCurrentA = raw
            return raw
        }
        val alpha = if (state == ChargeState.DISCHARGING) 0.55 else 0.40
        val smoothed = previous + alpha * (raw - previous)
        emaCurrentA = smoothed
        return smoothed
    }

    private fun smoothTemp(raw: Double?): Double? {
        if (raw == null || !raw.isFinite()) {
            emaTempC = null
            return null
        }
        val previous = emaTempC
        if (previous == null || abs(raw - previous) > 4.0) {
            emaTempC = raw
            return raw
        }
        val smoothed = previous + 0.25 * (raw - previous)
        emaTempC = smoothed
        return smoothed
    }

    private fun readChargeCounter(bm: BatteryManager?): Long? {
        if (bm == null) return null
        val raw = try {
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        } catch (_: Exception) {
            Long.MIN_VALUE
        }
        return raw.takeIf { it in 1..200_000_000L }
    }

    private fun readEnergyCounter(bm: BatteryManager?): Long? {
        if (bm == null) return null
        val raw = try {
            bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
        } catch (_: Exception) {
            Long.MIN_VALUE
        }
        return raw.takeIf { it > 0L }
    }

    private fun readMaxChargingCurrentA(intent: Intent?): Double? {
        if (intent == null) return null
        val raw = try {
            intent.getIntExtra(EXTRA_MAX_CHARGING_CURRENT, -1)
        } catch (_: Exception) {
            -1
        }
        if (raw <= 0) return null
        val amps = when {
            raw > 100_000 -> raw / 1_000_000.0   // 个别厂商按 µA 上报
            raw > 50 -> raw / 1_000.0            // 文档单位 mA
            else -> raw.toDouble()
        }
        return amps.takeIf { it in 0.05..20.0 }
    }

    private fun readMaxChargingVoltageV(intent: Intent?): Double? {
        if (intent == null) return null
        val raw = try {
            intent.getIntExtra(EXTRA_MAX_CHARGING_VOLTAGE, -1)
        } catch (_: Exception) {
            -1
        }
        if (raw <= 0) return null
        val volts = when {
            raw > 100_000 -> raw / 1_000_000.0   // 文档单位 µV
            raw > 1_000 -> raw / 1_000.0         // 个别厂商按 mV 上报
            else -> raw.toDouble()
        }
        return volts.takeIf { it in 1.0..60.0 }
    }

    private fun readCycleCount(intent: Intent?): Int? {
        if (intent == null) return null
        return try {
            val raw = intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
            raw.takeIf { it in 0..20_000 }
        } catch (_: Exception) {
            null
        }
    }

    private fun mapState(status: Int): ChargeState = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> ChargeState.CHARGING
        BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargeState.DISCHARGING
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargeState.NOT_CHARGING
        BatteryManager.BATTERY_STATUS_FULL -> ChargeState.FULL
        else -> ChargeState.UNKNOWN
    }

    private fun mapPlugType(plugged: Int): PlugType = when {
        plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> PlugType.AC
        plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> PlugType.USB
        plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> PlugType.WIRELESS
        plugged and 8 != 0 -> PlugType.DOCK // BATTERY_PLUGGED_DOCK 在部分版本才公开
        plugged != 0 -> PlugType.OTHER
        else -> PlugType.NONE
    }

    /** 供诊断页使用：不依赖粘性广播，直接读一次 sysfs。 */
    fun probeSysfs(force: Boolean): SysfsSnapshot = sysfsProbe.probe(force)

    private companion object {
        // 这两个 key 属于 Android 电池广播的厂商/兼容字段，部分 SDK 未公开常量。
        const val EXTRA_MAX_CHARGING_CURRENT = "max_charging_current"
        const val EXTRA_MAX_CHARGING_VOLTAGE = "max_charging_voltage"
    }
}
