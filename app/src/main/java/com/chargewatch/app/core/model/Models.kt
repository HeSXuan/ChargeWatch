package com.chargewatch.app.core.model

/** 充电状态，与 Android BatteryManager 的状态一一对应。 */
enum class ChargeState {
    CHARGING,
    DISCHARGING,
    NOT_CHARGING,
    FULL,
    UNKNOWN,
}

/** 充电器接入方式。 */
enum class PlugType {
    NONE,
    AC,
    USB,
    WIRELESS,
    DOCK,
    OTHER,
}

/** 功率数值的来源，用于在界面上区分“实测”和“估算”。 */
enum class PowerSource {
    /** 由系统 BatteryManager / 电池广播得到的实测值。 */
    BATTERY_MEASURED,

    /** 由可读的 sysfs 充电器节点得到的实测值。 */
    CHARGER_MEASURED,

    /** 依据电池输入功率 + 系统负载推算。 */
    ESTIMATED,

    UNAVAILABLE,
}

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

/**
 * 一次采样点。
 *
 * 所有功率单位为 W，电压 V，电流 A，温度 °C，电量百分比 0..100。
 * [powerInW] 为电池端输入功率（流入电池为正），[powerOutW] 为充电器输出功率。
 */
data class SamplePoint(
    val timestampMs: Long,
    val level: Int,
    val voltageV: Double,
    val currentA: Double,
    val powerInW: Double,
    val powerOutW: Double,
    val tempC: Double,
    val chargeCounterUAh: Long? = null,
) {
    val isValidPower: Boolean
        get() = voltageV > 0.5 && powerInW.isFinite() && powerInW >= 0.0 && powerInW < 300.0
}

/** 单个 sysfs 节点的探测结果。 */
data class SysfsNodeInfo(
    val path: String,
    val label: String,
    val rawValue: String?,
    val parsedValue: Double?,
    val unit: String,
    val readable: Boolean,
    val error: String? = null,
)

/** 一次 sysfs 探测快照。无 root 时大部分节点可能不可读，这是正常现象。 */
data class SysfsSnapshot(
    val chargerVoltageV: Double? = null,
    val chargerCurrentA: Double? = null,
    val batteryVoltageV: Double? = null,
    val batteryCurrentA: Double? = null,
    val nodes: List<SysfsNodeInfo> = emptyList(),
    val probedAtMs: Long = 0L,
) {
    /** 如果充电器侧电压、电流都可读，则给出实测充电器输出功率。 */
    val chargerPowerW: Double?
        get() {
            val v = chargerVoltageV ?: return null
            val i = chargerCurrentA ?: return null
            if (v < 0.5 || v > 60.0) return null
            if (!i.isFinite() || kotlin.math.abs(i) > 20.0) return null
            return v * kotlin.math.abs(i)
        }
}

/** 某一时刻的完整电池遥测快照。 */
data class BatterySnapshot(
    val timestampMs: Long,
    val level: Int,
    val state: ChargeState,
    val plugType: PlugType,
    val voltageV: Double,
    val currentA: Double,
    val powerInW: Double,
    val powerOutW: Double,
    val powerOutSource: PowerSource,
    val tempC: Double,
    val chargeCounterUAh: Long?,
    val energyCounterNWh: Long?,
    val maxChargingCurrentA: Double?,
    val maxChargingVoltageV: Double?,
    val sysfs: SysfsSnapshot? = null,
    val batteryHealth: Int = 0,
    val technology: String? = null,
    val cycleCount: Int? = null,
    val thermalStatus: Int = 0,
    val thermalHeadroom: Float? = null,
) {
    val isPlugged: Boolean
        get() = plugType != PlugType.NONE

    /** 充电器协商的电压 × 电流上限（部分机型系统会广播该信息）。 */
    val negotiatedMaxPowerW: Double?
        get() {
            val v = maxChargingVoltageV ?: return null
            val i = maxChargingCurrentA ?: return null
            if (v <= 0.0 || i <= 0.0) return null
            return v * i
        }

    fun toSample(): SamplePoint = SamplePoint(
        timestampMs = timestampMs,
        level = level,
        voltageV = voltageV,
        currentA = currentA,
        powerInW = powerInW,
        powerOutW = powerOutW,
        tempC = tempC,
        chargeCounterUAh = chargeCounterUAh,
    )
}

/** 一段充电过程（到 95%、或到拔出为止）的统计指标。 */
data class SessionMetrics(
    val durationSec: Long,
    val startLevel: Int,
    val endLevel: Int,
    val avgInputW: Double?,
    val peakInputW: Double?,
    val avgOutputW: Double?,
    val peakOutputW: Double?,
    val chargedMah: Double?,
    val chargedMahEstimated: Boolean,
    val energyInWh: Double?,
    val energyOutWh: Double?,
    val efficiencyPct: Double?,
    val maxTempC: Double?,
    val avgTempC: Double?,
    val sampleCount: Int,
)

/**
 * 一次充电会话。
 *
 * 插入充电器时开始；电量首次达到 [targetLevel]（默认 95%）时立即生成
 * [targetMetrics]（并落盘），因此即使随后应用被杀掉，95% 数据也不会丢失。
 * 拔出后补齐 [finalMetrics]。
 */
data class ChargingSession(
    val id: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val startLevel: Int,
    val endLevel: Int,
    val targetLevel: Int = 95,
    val targetReachedAt: Long? = null,
    val targetSnapshot: SamplePoint? = null,
    val startChargeCounterUAh: Long? = null,
    val endChargeCounterUAh: Long? = null,
    val startEnergyCounterNWh: Long? = null,
    val endEnergyCounterNWh: Long? = null,
    val targetMetrics: SessionMetrics? = null,
    val finalMetrics: SessionMetrics? = null,
    val plugType: PlugType = PlugType.NONE,
    val deviceModel: String = "",
    val note: String = "",
    val samples: List<SamplePoint> = emptyList(),
) {
    val isTargetReached: Boolean get() = targetReachedAt != null
    val isPartial: Boolean get() = targetReachedAt == null
    val targetDurationSec: Long? get() = targetReachedAt?.let { (it - startedAt) / 1000 }
    val totalDurationSec: Long? get() = endedAt?.let { (it - startedAt) / 1000 }
    val primaryMetrics: SessionMetrics? get() = targetMetrics ?: finalMetrics
}

/** 界面使用的进行中会话信息。 */
data class ActiveSessionInfo(
    val id: String,
    val startedAt: Long,
    val startLevel: Int,
    val targetLevel: Int,
    val targetReachedAt: Long? = null,
    val targetMetrics: SessionMetrics? = null,
)

/** 一段放电 / 使用过程的统计指标。 */
data class DischargeMetrics(
    val durationSec: Long,
    val startLevel: Int,
    val endLevel: Int,
    val avgPowerW: Double?,
    val peakPowerW: Double?,
    val consumedMah: Double?,
    val consumedEstimated: Boolean,
    val energyWh: Double?,
    val maxTempC: Double?,
    val avgTempC: Double?,
    val sampleCount: Int,
)

/**
 * 一次放电 / 使用记录：从电量 A% 用到 B%，记录用了多久、耗了多少电。
 *
 * 接入充电器时自动结束；也可在实时页手动开始/结束。
 */
data class DischargeSession(
    val id: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val startLevel: Int,
    val endLevel: Int,
    val startChargeCounterUAh: Long? = null,
    val endChargeCounterUAh: Long? = null,
    val startEnergyCounterNWh: Long? = null,
    val endEnergyCounterNWh: Long? = null,
    val metrics: DischargeMetrics? = null,
    val deviceModel: String = "",
    val note: String = "",
    val manual: Boolean = false,
    val samples: List<SamplePoint> = emptyList(),
) {
    val isActive: Boolean get() = endedAt == null
    val durationSec: Long? get() = endedAt?.let { (it - startedAt) / 1000 }
    val levelDrop: Int get() = (startLevel - endLevel).coerceAtLeast(0)
}

/** 界面使用的进行中放电记录信息。 */
data class ActiveDischargeInfo(
    val id: String,
    val startedAt: Long,
    val startLevel: Int,
    val startChargeCounterUAh: Long? = null,
    val manual: Boolean = false,
)

/** 实时页面的整体 UI 状态。 */
data class LiveUiState(
    val snapshot: BatterySnapshot? = null,
    val points: List<SamplePoint> = emptyList(),
    val serviceRunning: Boolean = false,
    val activeSession: ActiveSessionInfo? = null,
    val activeDischarge: ActiveDischargeInfo? = null,
    val latestReport: ChargingSession? = null,
    val reportNonce: Long = 0L,
)
