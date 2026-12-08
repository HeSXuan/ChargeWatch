package com.chargewatch.app.data

import android.content.Context
import com.chargewatch.app.core.model.DeepBatteryInfo
import com.chargewatch.app.core.model.DeepBatteryStats
import com.chargewatch.app.core.model.DeepDisplayInfo
import com.chargewatch.app.core.model.DeepReadResult
import com.chargewatch.app.core.model.DeepSnapshot
import com.chargewatch.app.core.model.DeepThermalInfo
import com.chargewatch.app.core.model.DeepThermalZone
import com.chargewatch.app.core.model.DeepTopApp
import com.chargewatch.app.core.model.DeepWifiInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * ADB 深度桥接数据仓库。
 *
 * 电脑脚本通过 `am broadcast` 把 JSON（Base64）发给 [DeepBridgeReceiver]，
 * 接收器写入 App 内部 filesDir/adb_deep/latest.json；App 无 INTERNET、
 * 无存储权限，也不需要 root。
 */
class DeepBridgeRepository(context: Context) {

    private val appContext = context.applicationContext

    fun directory(): File = File(appContext.filesDir, "adb_deep").apply { mkdirs() }

    fun latestFile(): File = File(directory(), "latest.json")

    /** 接收电脑端广播后保存；返回是否接受。 */
    fun saveFromBridge(json: String, token: String?): Boolean {
        if (token != BRIDGE_TOKEN) return false
        return try {
            val root = JSONObject(json)
            // 至少包含一个已知字段，避免写入垃圾
            if (!root.has("battery") && !root.has("thermal")) return false
            latestFile().writeText(json)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun read(): DeepReadResult {
        val file = latestFile()
        if (!file.exists()) {
            return DeepReadResult(error = "未收到 ADB 深度数据（请先运行电脑桥接脚本）")
        }
        return try {
            val root = JSONObject(file.readText())
            val fileAge = (System.currentTimeMillis() - file.lastModified()).coerceAtLeast(0)
            val snapshot = parse(root, file.lastModified())
            DeepReadResult(snapshot = snapshot, fileAgeMs = fileAge)
        } catch (e: Exception) {
            DeepReadResult(error = "深度数据解析失败：${e.message}")
        }
    }

    companion object {
        const val ACTION_DEEP_DATA = "com.chargewatch.app.action.ADB_DEEP_DATA"
        const val EXTRA_B64 = "b64"
        const val EXTRA_TOKEN = "token"
        const val BRIDGE_TOKEN = "chargewatch-deep-2026"
        const val RECEIVER_CLASS = "com.chargewatch.app.data.DeepBridgeReceiver"
    }

    /** 把 dumpsys batterystats 学到的实际容量写回设置（需用户开启容量学习）。 */
    fun applyLearnedCapacity(settings: SettingsStore, snapshot: DeepSnapshot?): Boolean {
        val learned = snapshot?.stats?.learnedCapacityMah ?: return false
        if (!settings.current.autoLearnCapacity) return false
        if (learned !in 500.0..30000.0) return false
        settings.learnCapacity(learned)
        return true
    }

    private fun parse(root: JSONObject, fallbackTime: Long): DeepSnapshot {
        val batteryObj = root.optJSONObject("battery") ?: JSONObject()
        val thermalObj = root.optJSONObject("thermal") ?: JSONObject()
        val statsObj = root.optJSONObject("batterystats") ?: JSONObject()
        val displayObj = root.optJSONObject("display") ?: JSONObject()
        val wifiObj = root.optJSONObject("wifi") ?: JSONObject()

        val zones = mutableListOf<DeepThermalZone>()
        thermalObj.optJSONArray("zones")?.let { array ->
            for (i in 0 until array.length()) {
                val z = array.optJSONObject(i) ?: continue
                val name = z.optString("name", "")
                val temp = z.optDoubleOrNull("tempC") ?: continue
                if (name.isNotBlank()) {
                    zones += DeepThermalZone(name, temp, z.optIntOrNull("type"))
                }
            }
        }

        val topApps = mutableListOf<DeepTopApp>()
        statsObj.optJSONArray("topApps")?.let { array ->
            for (i in 0 until array.length()) {
                val a = array.optJSONObject(i) ?: continue
                topApps += DeepTopApp(
                    uid = a.optIntOrNull("uid"),
                    packageName = a.optStringOrNull("package"),
                    label = a.optStringOrNull("label"),
                    totalMah = a.optDoubleOrNull("mah"),
                    foregroundSec = a.optLongOrNull("fgSec"),
                    backgroundSec = a.optLongOrNull("bgSec"),
                    foregroundServiceSec = a.optLongOrNull("fgsSec"),
                )
            }
        }

        return DeepSnapshot(
            generatedAt = root.optLongOrNull("generatedAt") ?: fallbackTime,
            device = root.optStringOrNull("device"),
            android = root.optStringOrNull("android"),
            battery = DeepBatteryInfo(
                level = batteryObj.optIntOrNull("level"),
                status = batteryObj.optIntOrNull("status"),
                voltageMv = batteryObj.optIntOrNull("voltageMv"),
                tempC = batteryObj.optDoubleOrNull("tempC"),
                chargeCounterMah = batteryObj.optDoubleOrNull("chargeCounterMah"),
                maxCurrentMa = batteryObj.optIntOrNull("maxCurrentMa"),
                maxVoltageMv = batteryObj.optIntOrNull("maxVoltageMv"),
                acPowered = batteryObj.optBooleanOrNull("acPowered"),
                wirelessPowered = batteryObj.optBooleanOrNull("wirelessPowered"),
            ),
            thermal = DeepThermalInfo(
                status = thermalObj.optIntOrNull("status"),
                batteryC = thermalObj.optDoubleOrNull("batteryC"),
                skinC = thermalObj.optDoubleOrNull("skinC"),
                cpuMaxC = thermalObj.optDoubleOrNull("cpuMaxC"),
                cpuAvgC = thermalObj.optDoubleOrNull("cpuAvgC"),
                gpuMaxC = thermalObj.optDoubleOrNull("gpuMaxC"),
                npuMaxC = thermalObj.optDoubleOrNull("npuMaxC"),
                zones = zones,
            ),
            stats = DeepBatteryStats(
                estimatedCapacityMah = statsObj.optDoubleOrNull("estimatedCapacityMah"),
                learnedCapacityMah = statsObj.optDoubleOrNull("learnedCapacityMah"),
                minLearnedMah = statsObj.optDoubleOrNull("minLearnedMah"),
                maxLearnedMah = statsObj.optDoubleOrNull("maxLearnedMah"),
                timeOnBatterySec = statsObj.optLongOrNull("timeOnBatterySec"),
                screenOnSec = statsObj.optLongOrNull("screenOnSec"),
                dischargeMah = statsObj.optDoubleOrNull("dischargeMah"),
                screenOnDischargeMah = statsObj.optDoubleOrNull("screenOnDischargeMah"),
                screenOffDischargeMah = statsObj.optDoubleOrNull("screenOffDischargeMah"),
                wifiDrainMah = statsObj.optDoubleOrNull("wifiDrainMah"),
                bluetoothDrainMah = statsObj.optDoubleOrNull("bluetoothDrainMah"),
                partialWakelockSec = statsObj.optLongOrNull("partialWakelockSec"),
                screenOnCount = statsObj.optIntOrNull("screenOnCount"),
            ),
            topApps = topApps,
            display = DeepDisplayInfo(
                width = displayObj.optIntOrNull("width"),
                height = displayObj.optIntOrNull("height"),
                refreshRate = displayObj.optDoubleOrNull("refreshRate"),
                modeId = displayObj.optIntOrNull("modeId"),
            ),
            wifi = DeepWifiInfo(
                ssid = wifiObj.optStringOrNull("ssid"),
                rssi = wifiObj.optIntOrNull("rssi"),
                linkSpeedMbps = wifiObj.optIntOrNull("linkSpeedMbps"),
                frequencyMhz = wifiObj.optIntOrNull("frequencyMhz"),
                standard = wifiObj.optStringOrNull("standard"),
            ),
        )
    }
}

private fun JSONObject.optIntOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun JSONObject.optLongOrNull(key: String): Long? =
    if (!has(key) || isNull(key)) null else optLong(key)

private fun JSONObject.optDoubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeIf { it.isFinite() }

private fun JSONObject.optStringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun JSONObject.optBooleanOrNull(key: String): Boolean? =
    if (!has(key) || isNull(key)) null else optBoolean(key)

@Suppress("unused")
private fun JSONArray.toObjectList(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
