package com.chargewatch.app.data

import android.os.Build
import com.chargewatch.app.core.model.ActiveSessionInfo
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.session.SessionAnalyzer
import java.util.UUID

/** 95% 报告等事件的回调，由前台服务实现（发通知）。 */
interface SessionEvents {
    fun onTargetReached(session: ChargingSession)
    fun onSessionFinished(session: ChargingSession)
}

/**
 * 充电会话状态机：
 *
 * 接入充电器 → 开始记录 → 首次达到目标（默认 95%）→ 立即落盘并回调生成报告
 * → 继续采样 → 拔出 → 补齐最终统计并保存。
 *
 * 所有方法都在服务的工作线程（Dispatchers.IO）调用，内部做同步文件写入。
 */
class SessionRecorder(
    private val settingsStore: SettingsStore,
    private val store: SessionStore,
    private val repository: SessionRepository,
    private val live: LiveTelemetryStore,
) {

    var events: SessionEvents? = null

    private var active: ChargingSession? = null
    private var lastSampleAtMs = 0L
    private var lastPersistAtMs = 0L
    private var lastSnapshot: BatterySnapshot? = null

    /** 服务启动时调用：恢复未完成的会话；若已拔出则补结束，若插着则继续。 */
    fun restore(snapshot: BatterySnapshot) {
        lastSnapshot = snapshot
        val saved = store.loadActive()
        if (saved != null) {
            if (snapshot.isPlugged) {
                val lastSample = saved.samples.lastOrNull()
                val lastAt = lastSample?.timestampMs ?: saved.startedAt
                val gapMs = snapshot.timestampMs - lastAt
                val levelDropped = lastSample != null && snapshot.level + 2 < lastSample.level
                if (gapMs > 30 * 60_000L || levelDropped) {
                    // 服务长时间未运行，或电量明显回落（期间已拔插/放电）：
                    // 先把旧会话收尾，再按当前充电状态开始新会话，避免两段充电被合并。
                    active = saved.copy(
                        endedAt = lastAt,
                        endLevel = lastSample?.level ?: saved.endLevel,
                        endChargeCounterUAh = lastSample?.chargeCounterUAh ?: saved.endChargeCounterUAh,
                        note = saved.note.ifBlank { "服务中断，自动补结束" },
                    )
                    finishInternal(endedAtMs = lastAt, shouldFinalize = true, notify = false)
                    active = null
                    live.setActive(null)
                } else {
                    active = saved
                    live.setActive(saved.toActiveInfo())
                    if (saved.targetReachedAt != null) {
                        live.setLatestReport(saved)
                    }
                    lastSampleAtMs = lastAt
                }
            } else {
                // 服务被杀期间已拔出：用最后一个采样点收尾
                val lastSample = saved.samples.lastOrNull()
                if (lastSample != null) {
                    val finished = saved.copy(
                        endedAt = lastSample.timestampMs,
                        endLevel = lastSample.level,
                        endChargeCounterUAh = lastSample.chargeCounterUAh ?: saved.endChargeCounterUAh,
                    )
                    active = finished
                    finishInternal(endedAtMs = lastSample.timestampMs, shouldFinalize = true, notify = false)
                } else {
                    store.clearActive()
                }
                active = null
                live.setActive(null)
            }
        }
        // 恢复后立刻走一遍正常流程（可能是开始新会话或继续记录）
        onSnapshot(snapshot)
    }

    fun onSnapshot(snapshot: BatterySnapshot) {
        lastSnapshot = snapshot
        val current = active
        if (!snapshot.isPlugged) {
            if (current != null) {
                finish(snapshot)
            }
            live.setActive(null)
            return
        }
        if (current == null) {
            if (snapshot.level >= 100) {
                // 100% 时插着充电器没有充电过程，等待电量下降后再开始
                live.setActive(null)
                return
            }
            start(snapshot)
        } else {
            record(current, snapshot)
        }
    }

    /** 用户手动停止监测 / 服务正常销毁时调用。 */
    fun finishOnServiceStop() {
        val current = active ?: return
        val snapshot = lastSnapshot
        val endedAt = snapshot?.timestampMs ?: current.samples.lastOrNull()?.timestampMs ?: System.currentTimeMillis()
        finishInternal(endedAtMs = endedAt, shouldFinalize = true, notify = false)
        live.setActive(null)
        active = null
    }

    /** 当前活动会话（供服务/UI查询）。 */
    fun activeSession(): ChargingSession? = active

    private fun start(snapshot: BatterySnapshot) {
        val now = snapshot.timestampMs
        val settings = settingsStore.current
        val session = ChargingSession(
            id = UUID.randomUUID().toString(),
            startedAt = now,
            startLevel = snapshot.level,
            endLevel = snapshot.level,
            targetLevel = settings.targetLevel,
            startChargeCounterUAh = snapshot.chargeCounterUAh,
            endChargeCounterUAh = snapshot.chargeCounterUAh,
            startEnergyCounterNWh = snapshot.energyCounterNWh,
            endEnergyCounterNWh = snapshot.energyCounterNWh,
            plugType = snapshot.plugType,
            deviceModel = deviceName(),
            samples = listOf(snapshot.toSample()),
        )
        active = session
        lastSampleAtMs = now
        lastPersistAtMs = now
        store.saveActive(session)
        live.setActive(session.toActiveInfo())

        if (snapshot.level >= session.targetLevel) {
            // 插上时已经高于目标电量：仍生成一条带说明的报告，避免丢数据
            reachTarget(session, snapshot, note = "接入时电量已高于目标（${snapshot.level}%）")
        }
    }

    private fun record(session: ChargingSession, snapshot: BatterySnapshot) {
        var updated = session.copy(
            endLevel = snapshot.level,
            endChargeCounterUAh = snapshot.chargeCounterUAh ?: session.endChargeCounterUAh,
            endEnergyCounterNWh = snapshot.energyCounterNWh ?: session.endEnergyCounterNWh,
        )
        val intervalMs = settingsStore.current.sampleIntervalSec * 1000L
        val due = lastSampleAtMs == 0L || snapshot.timestampMs - lastSampleAtMs >= intervalMs
        if (due) {
            updated = updated.copy(samples = (updated.samples + snapshot.toSample()).takeLast(MAX_SAMPLES))
            lastSampleAtMs = snapshot.timestampMs
        }
        active = updated
        live.setActive(updated.toActiveInfo())

        if (updated.targetReachedAt == null && snapshot.level >= updated.targetLevel) {
            reachTarget(updated, snapshot, note = null)
            return
        }

        // 周期保存活动会话，防止进程被杀丢数据（目标达成时已单独落盘）
        val persistIntervalMs = (settingsStore.current.sampleIntervalSec * 3_000L).coerceAtLeast(15_000L)
        if (snapshot.timestampMs - lastPersistAtMs >= persistIntervalMs) {
            store.saveActive(updated)
            lastPersistAtMs = snapshot.timestampMs
        }
    }

    private fun reachTarget(session: ChargingSession, snapshot: BatterySnapshot, note: String?) {
        val capacity = settingsStore.current.effectiveCapacityMah
        val targetSample = snapshot.toSample()
        var updated = session
        if (updated.samples.lastOrNull()?.timestampMs != targetSample.timestampMs) {
            updated = updated.copy(samples = (updated.samples + targetSample).takeLast(MAX_SAMPLES))
            lastSampleAtMs = targetSample.timestampMs
        }
        updated = updated.copy(
            targetReachedAt = snapshot.timestampMs,
            targetSnapshot = targetSample,
            endLevel = snapshot.level,
            endChargeCounterUAh = snapshot.chargeCounterUAh ?: session.endChargeCounterUAh,
            endEnergyCounterNWh = snapshot.energyCounterNWh ?: session.endEnergyCounterNWh,
            note = note ?: session.note,
        )
        updated = updated.copy(
            targetMetrics = SessionAnalyzer.targetMetrics(
                session = updated,
                capacityMah = capacity,
                endEnergyCounterNWh = snapshot.energyCounterNWh,
            )
        )
        active = updated
        repository.save(updated)
        store.saveActive(updated)
        lastPersistAtMs = snapshot.timestampMs
        live.setActive(updated.toActiveInfo())
        live.setLatestReport(updated)
        events?.onTargetReached(updated)
    }

    private fun finish(snapshot: BatterySnapshot) {
        val current = active ?: return
        val updated = current.copy(
            endedAt = snapshot.timestampMs,
            endLevel = snapshot.level,
            endChargeCounterUAh = snapshot.chargeCounterUAh ?: current.endChargeCounterUAh,
            endEnergyCounterNWh = snapshot.energyCounterNWh ?: current.endEnergyCounterNWh,
        )
        active = updated
        finishInternal(endedAtMs = snapshot.timestampMs, shouldFinalize = true, notify = true)
        active = null
        live.setActive(null)
    }

    private fun finishInternal(endedAtMs: Long, shouldFinalize: Boolean, notify: Boolean) {
        val current = active ?: return
        if (!shouldFinalize) return
        val capacity = settingsStore.current.effectiveCapacityMah
        val finalized = current.copy(
            endedAt = endedAtMs,
            finalMetrics = SessionAnalyzer.finalMetrics(current.copy(endedAt = endedAtMs), capacity),
            endLevel = current.endLevel,
            endChargeCounterUAh = current.endChargeCounterUAh,
        )
        val shouldSave = finalized.isTargetReached || settingsStore.current.savePartialSessions
        if (shouldSave) {
            repository.save(finalized)
        }
        store.clearActive()
        if (notify) {
            events?.onSessionFinished(finalized)
        }
        lastSampleAtMs = 0L
    }

    private fun deviceName(): String = DeviceProfile.deviceName()

    private fun ChargingSession.toActiveInfo(): ActiveSessionInfo = ActiveSessionInfo(
        id = id,
        startedAt = startedAt,
        startLevel = startLevel,
        targetLevel = targetLevel,
        targetReachedAt = targetReachedAt,
        targetMetrics = targetMetrics,
    )

    private companion object {
        const val MAX_SAMPLES = 20_000
    }
}
