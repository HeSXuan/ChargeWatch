package com.chargewatch.app.data

import android.content.Context
import com.chargewatch.app.core.model.DischargeMetrics
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.core.model.SamplePoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** DischargeSession 的 JSON 序列化（与充电会话分开存储）。 */
object DischargeJson {

    fun toJson(session: DischargeSession): JSONObject = JSONObject().apply {
        put("v", 1)
        put("id", session.id)
        put("startedAt", session.startedAt)
        put("endedAt", session.endedAt ?: JSONObject.NULL)
        put("startLevel", session.startLevel)
        put("endLevel", session.endLevel)
        put("startCounterUAh", session.startChargeCounterUAh ?: JSONObject.NULL)
        put("endCounterUAh", session.endChargeCounterUAh ?: JSONObject.NULL)
        put("startEnergyNWh", session.startEnergyCounterNWh ?: JSONObject.NULL)
        put("endEnergyNWh", session.endEnergyCounterNWh ?: JSONObject.NULL)
        put("metrics", session.metrics?.let { metricsToJson(it) } ?: JSONObject.NULL)
        put("deviceModel", session.deviceModel)
        put("note", session.note)
        put("manual", session.manual)
        put("samples", JSONArray().apply {
            session.samples.forEach { put(sampleToArray(it)) }
        })
    }

    fun fromJson(root: JSONObject): DischargeSession? = try {
        val samples = root.optJSONArray("samples")?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                array.optJSONArray(i)?.let { sampleFromArray(it) }
            }
        } ?: emptyList()
        DischargeSession(
            id = root.getString("id"),
            startedAt = root.getLong("startedAt"),
            endedAt = root.optLongOrNull("endedAt"),
            startLevel = root.optInt("startLevel", 0),
            endLevel = root.optInt("endLevel", 0),
            startChargeCounterUAh = root.optLongOrNull("startCounterUAh"),
            endChargeCounterUAh = root.optLongOrNull("endCounterUAh"),
            startEnergyCounterNWh = root.optLongOrNull("startEnergyNWh"),
            endEnergyCounterNWh = root.optLongOrNull("endEnergyNWh"),
            metrics = root.optJSONObject("metrics")?.let { metricsFromJson(it) },
            deviceModel = root.optString("deviceModel", ""),
            note = root.optString("note", ""),
            manual = root.optBoolean("manual", false),
            samples = samples,
        )
    } catch (_: Exception) {
        null
    }

    private fun sampleToArray(p: SamplePoint): JSONArray = JSONArray().apply {
        put(p.timestampMs)
        put(p.level)
        put(p.voltageV)
        put(p.currentA)
        put(p.powerInW)
        put(p.powerOutW)
        put(p.tempC)
        put(p.chargeCounterUAh ?: JSONObject.NULL)
    }

    private fun sampleFromArray(a: JSONArray): SamplePoint = SamplePoint(
        timestampMs = a.optLong(0),
        level = a.optInt(1),
        voltageV = a.optDouble(2, 0.0),
        currentA = a.optDouble(3, 0.0),
        powerInW = a.optDouble(4, 0.0),
        powerOutW = a.optDouble(5, 0.0),
        tempC = a.optDouble(6, 0.0),
        chargeCounterUAh = a.optLongOrNull(7),
    )

    private fun metricsToJson(m: DischargeMetrics): JSONObject = JSONObject().apply {
        put("durationSec", m.durationSec)
        put("startLevel", m.startLevel)
        put("endLevel", m.endLevel)
        put("avgPowerW", m.avgPowerW ?: JSONObject.NULL)
        put("peakPowerW", m.peakPowerW ?: JSONObject.NULL)
        put("consumedMah", m.consumedMah ?: JSONObject.NULL)
        put("consumedEstimated", m.consumedEstimated)
        put("energyWh", m.energyWh ?: JSONObject.NULL)
        put("maxTempC", m.maxTempC ?: JSONObject.NULL)
        put("avgTempC", m.avgTempC ?: JSONObject.NULL)
        put("sampleCount", m.sampleCount)
    }

    private fun metricsFromJson(o: JSONObject): DischargeMetrics = DischargeMetrics(
        durationSec = o.optLong("durationSec"),
        startLevel = o.optInt("startLevel"),
        endLevel = o.optInt("endLevel"),
        avgPowerW = o.optDoubleOrNull("avgPowerW"),
        peakPowerW = o.optDoubleOrNull("peakPowerW"),
        consumedMah = o.optDoubleOrNull("consumedMah"),
        consumedEstimated = o.optBoolean("consumedEstimated", false),
        energyWh = o.optDoubleOrNull("energyWh"),
        maxTempC = o.optDoubleOrNull("maxTempC"),
        avgTempC = o.optDoubleOrNull("avgTempC"),
        sampleCount = o.optInt("sampleCount"),
    )
}

private fun JSONObject.optLongOrNull(key: String): Long? =
    if (!has(key) || isNull(key)) null else optLong(key)

private fun JSONArray.optLongOrNull(index: Int): Long? =
    if (isNull(index)) null else optLong(index)

private fun JSONObject.optDoubleOrNull(key: String): Double? =
    if (!has(key) || isNull(key)) null else optDouble(key).takeIf { it.isFinite() }

/** 放电记录文件存储：filesDir/discharge_sessions/<id>.json。 */
class DischargeStore(context: Context) {

    private val appContext = context.applicationContext
    private val sessionDir: File = File(appContext.filesDir, "discharge_sessions").apply { mkdirs() }
    private val activeFile: File = File(appContext.filesDir, "active_discharge.json")

    @Synchronized
    fun save(session: DischargeSession): Boolean = try {
        writeAtomic(File(sessionDir, "${session.id}.json"), DischargeJson.toJson(session).toString())
        true
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun saveActive(session: DischargeSession): Boolean = try {
        writeAtomic(activeFile, DischargeJson.toJson(session).toString())
        true
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun loadActive(): DischargeSession? = try {
        if (activeFile.exists()) DischargeJson.fromJson(JSONObject(activeFile.readText())) else null
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun clearActive() {
        runCatching { activeFile.delete() }
    }

    @Synchronized
    fun loadAll(): List<DischargeSession> {
        val files = sessionDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file ->
            try {
                DischargeJson.fromJson(JSONObject(file.readText()))
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.startedAt }
    }

    @Synchronized
    fun delete(id: String) {
        runCatching { File(sessionDir, "$id.json").delete() }
    }

    @Synchronized
    fun clearAll() {
        sessionDir.listFiles()?.forEach { runCatching { it.delete() } }
        clearActive()
    }

    fun totalSizeBytes(): Long = try {
        (sessionDir.listFiles()?.sumOf { it.length() } ?: 0L) + activeFile.length()
    } catch (_: Exception) {
        0L
    }

    fun cacheDir(): File = File(appContext.cacheDir, "exports").apply { mkdirs() }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (target.exists() && !target.delete()) throw IllegalStateException("无法覆盖 ${target.name}")
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }
}
