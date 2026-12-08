package com.chargewatch.app.data

import android.content.Context
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.PlugType
import com.chargewatch.app.core.model.SamplePoint
import com.chargewatch.app.core.model.SessionMetrics
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** ChargingSession 的 JSON 序列化。采样点用数组压缩，减少文件体积。 */
object SessionJson {

    private const val VERSION = 1

    fun toJson(session: ChargingSession): JSONObject = JSONObject().apply {
        put("v", VERSION)
        put("id", session.id)
        put("startedAt", session.startedAt)
        putOpt("endedAt", session.endedAt)
        put("startLevel", session.startLevel)
        put("endLevel", session.endLevel)
        put("targetLevel", session.targetLevel)
        putOpt("targetReachedAt", session.targetReachedAt)
        putOpt("targetSnapshot", session.targetSnapshot?.let { sampleToArray(it) })
        putOpt("startCounterUAh", session.startChargeCounterUAh)
        putOpt("endCounterUAh", session.endChargeCounterUAh)
        putOpt("startEnergyNWh", session.startEnergyCounterNWh)
        putOpt("endEnergyNWh", session.endEnergyCounterNWh)
        putOpt("targetMetrics", session.targetMetrics?.let { metricsToJson(it) })
        putOpt("finalMetrics", session.finalMetrics?.let { metricsToJson(it) })
        put("plugType", session.plugType.name)
        put("deviceModel", session.deviceModel)
        put("note", session.note)
        put("samples", JSONArray().apply {
            session.samples.forEach { put(sampleToArray(it)) }
        })
    }

    fun fromJson(root: JSONObject): ChargingSession? = try {
        val samples = root.optJSONArray("samples")?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                array.optJSONArray(i)?.let { sampleFromArray(it) }
            }
        } ?: emptyList()
        ChargingSession(
            id = root.getString("id"),
            startedAt = root.getLong("startedAt"),
            endedAt = root.optLongOrNull("endedAt"),
            startLevel = root.optInt("startLevel", 0),
            endLevel = root.optInt("endLevel", 0),
            targetLevel = root.optInt("targetLevel", 95),
            targetReachedAt = root.optLongOrNull("targetReachedAt"),
            targetSnapshot = root.optJSONArray("targetSnapshot")?.let { sampleFromArray(it) },
            startChargeCounterUAh = root.optLongOrNull("startCounterUAh"),
            endChargeCounterUAh = root.optLongOrNull("endCounterUAh"),
            startEnergyCounterNWh = root.optLongOrNull("startEnergyNWh"),
            endEnergyCounterNWh = root.optLongOrNull("endEnergyNWh"),
            targetMetrics = root.optJSONObject("targetMetrics")?.let { metricsFromJson(it) },
            finalMetrics = root.optJSONObject("finalMetrics")?.let { metricsFromJson(it) },
            plugType = runCatching { PlugType.valueOf(root.optString("plugType", "NONE")) }
                .getOrDefault(PlugType.NONE),
            deviceModel = root.optString("deviceModel", ""),
            note = root.optString("note", ""),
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

    private fun metricsToJson(m: SessionMetrics): JSONObject = JSONObject().apply {
        put("durationSec", m.durationSec)
        put("startLevel", m.startLevel)
        put("endLevel", m.endLevel)
        putOpt("avgInputW", m.avgInputW)
        putOpt("peakInputW", m.peakInputW)
        putOpt("avgOutputW", m.avgOutputW)
        putOpt("peakOutputW", m.peakOutputW)
        putOpt("chargedMah", m.chargedMah)
        put("chargedMahEstimated", m.chargedMahEstimated)
        putOpt("energyInWh", m.energyInWh)
        putOpt("energyOutWh", m.energyOutWh)
        putOpt("efficiencyPct", m.efficiencyPct)
        putOpt("maxTempC", m.maxTempC)
        putOpt("avgTempC", m.avgTempC)
        put("sampleCount", m.sampleCount)
    }

    private fun metricsFromJson(o: JSONObject): SessionMetrics = SessionMetrics(
        durationSec = o.optLong("durationSec"),
        startLevel = o.optInt("startLevel"),
        endLevel = o.optInt("endLevel"),
        avgInputW = o.optDoubleOrNull("avgInputW"),
        peakInputW = o.optDoubleOrNull("peakInputW"),
        avgOutputW = o.optDoubleOrNull("avgOutputW"),
        peakOutputW = o.optDoubleOrNull("peakOutputW"),
        chargedMah = o.optDoubleOrNull("chargedMah"),
        chargedMahEstimated = o.optBoolean("chargedMahEstimated", false),
        energyInWh = o.optDoubleOrNull("energyInWh"),
        energyOutWh = o.optDoubleOrNull("energyOutWh"),
        efficiencyPct = o.optDoubleOrNull("efficiencyPct"),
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

/** 会话文件存储：filesDir/sessions/<id>.json，另有 active_session.json 用于崩溃恢复。 */
class SessionStore(context: Context) {

    private val appContext = context.applicationContext
    private val sessionDir: File = File(appContext.filesDir, "sessions").apply { mkdirs() }
    private val activeFile: File = File(appContext.filesDir, "active_session.json")

    @Synchronized
    fun save(session: ChargingSession): Boolean = try {
        writeAtomic(
            File(sessionDir, "${session.id}.json"),
            SessionJson.toJson(session).toString(),
        )
        true
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun saveActive(session: ChargingSession): Boolean = try {
        writeAtomic(activeFile, SessionJson.toJson(session).toString())
        true
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun loadActive(): ChargingSession? = try {
        if (activeFile.exists()) {
            SessionJson.fromJson(JSONObject(activeFile.readText()))
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun clearActive() {
        runCatching { activeFile.delete() }
    }

    @Synchronized
    fun loadAll(): List<ChargingSession> {
        val files = sessionDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { file ->
            try {
                SessionJson.fromJson(JSONObject(file.readText()))
            } catch (_: Exception) {
                null
            }
        }.sortedByDescending { it.startedAt }
    }

    @Synchronized
    fun load(id: String): ChargingSession? {
        val file = File(sessionDir, "$id.json")
        if (!file.exists()) return null
        return try {
            SessionJson.fromJson(JSONObject(file.readText()))
        } catch (_: Exception) {
            null
        }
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
        if (target.exists() && !target.delete()) {
            throw IllegalStateException("无法覆盖 ${target.name}")
        }
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }
}
