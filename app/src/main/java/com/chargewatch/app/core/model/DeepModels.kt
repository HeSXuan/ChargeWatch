package com.chargewatch.app.core.model

/** ADB 深度桥接数据模型（由电脑通过 adb 写入应用外部目录，App 只读展示）。 */
data class DeepBatteryInfo(
    val level: Int? = null,
    val status: Int? = null,
    val voltageMv: Int? = null,
    val tempC: Double? = null,
    val chargeCounterMah: Double? = null,
    val maxCurrentMa: Int? = null,
    val maxVoltageMv: Int? = null,
    val acPowered: Boolean? = null,
    val wirelessPowered: Boolean? = null,
)

data class DeepThermalZone(
    val name: String,
    val tempC: Double,
    val type: Int? = null,
)

data class DeepThermalInfo(
    val status: Int? = null,
    val batteryC: Double? = null,
    val skinC: Double? = null,
    val cpuMaxC: Double? = null,
    val cpuAvgC: Double? = null,
    val gpuMaxC: Double? = null,
    val npuMaxC: Double? = null,
    val zones: List<DeepThermalZone> = emptyList(),
)

data class DeepBatteryStats(
    val estimatedCapacityMah: Double? = null,
    val learnedCapacityMah: Double? = null,
    val minLearnedMah: Double? = null,
    val maxLearnedMah: Double? = null,
    val timeOnBatterySec: Long? = null,
    val screenOnSec: Long? = null,
    val dischargeMah: Double? = null,
    val screenOnDischargeMah: Double? = null,
    val screenOffDischargeMah: Double? = null,
    val wifiDrainMah: Double? = null,
    val bluetoothDrainMah: Double? = null,
    val partialWakelockSec: Long? = null,
    val screenOnCount: Int? = null,
)

data class DeepTopApp(
    val uid: Int? = null,
    val packageName: String? = null,
    val label: String? = null,
    val totalMah: Double? = null,
    val foregroundSec: Long? = null,
    val backgroundSec: Long? = null,
    val foregroundServiceSec: Long? = null,
)

data class DeepDisplayInfo(
    val width: Int? = null,
    val height: Int? = null,
    val refreshRate: Double? = null,
    val modeId: Int? = null,
)

data class DeepWifiInfo(
    val ssid: String? = null,
    val rssi: Int? = null,
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val standard: String? = null,
)

data class DeepSnapshot(
    val generatedAt: Long,
    val device: String? = null,
    val android: String? = null,
    val battery: DeepBatteryInfo = DeepBatteryInfo(),
    val thermal: DeepThermalInfo = DeepThermalInfo(),
    val stats: DeepBatteryStats = DeepBatteryStats(),
    val topApps: List<DeepTopApp> = emptyList(),
    val display: DeepDisplayInfo = DeepDisplayInfo(),
    val wifi: DeepWifiInfo = DeepWifiInfo(),
)

data class DeepReadResult(
    val snapshot: DeepSnapshot? = null,
    val fileAgeMs: Long? = null,
    val error: String? = null,
)
