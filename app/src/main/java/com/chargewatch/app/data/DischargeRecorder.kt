package com.chargewatch.app.data

import android.os.Build
import com.chargewatch.app.core.model.ActiveDischargeInfo
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.DischargeSession
import com.chargewatch.app.core.session.DischargeAnalyzer
import java.util.UUID

/**
 * 放电 / 使用记录状态机。
 *
 * 默认在拔掉充电器后自动开始，记录“从 A% 用到 B%、用了多久、耗了多少电”，
 * 插上充电器时自动结束；也可在实时页手动开始 / 结束。
 */
class DischargeRecorder(
    private val settingsStore: SettingsStore,
    private val store: DischargeStore,
    private val repository: DischargeRepository,
    private val live: LiveTelemetryStore,
) {

    private var active: DischargeSession? = null
    private var lastSampleAtMs = 0L
    private var lastPersistAtMs = 0L
    private var lastSnapshot: BatterySnapshot? = null

    /** 用户手动结束后，直到下一次插拔循环前不再自动开始。 */
    private var suppressAuto = false

    fun restore(snapshot: BatterySnapshot) {
        lastSnapshot = snapshot
        val saved = store.loadActive()
        if (saved != null) {
            val lastSample = saved.samples.lastOrNull()
            val lastAt = lastSample?.timestampMs ?: saved.startedAt
            if (snapshot.isPlugged) {
                finish(
                    saved,
                    endedAt = lastAt,
                    endLevel = lastSample?.level ?: saved.endLevel,
                    endCounter = lastSample?.chargeCounterUAh ?: saved.endChargeCounterUAh,
                    endEnergy = saved.endEnergyCounterNWh,
                )
            } else {
                val gap = snapshot.timestampMs - lastAt
                // 服务中断期间电量明显上升，说明期间充过电：不再把两段使用合并
                val levelJumped = snapshot.level > saved.startLevel + 2
                if (gap > 30 * 60_000L || levelJumped) {
                    finish(
                        saved,
                        endedAt = lastAt,
                        endLevel = lastSample?.level ?: saved.endLevel,
                        endCounter = lastSample?.chargeCounterUAh ?: saved.endChargeCounterUAh,
                        endEnergy = saved.endEnergyCounterNWh,
                    )
                } else {
                    active = saved
                    lastSampleAtMs = lastAt
                    live.setActiveDischarge(saved.toActiveInfo())
                }
            }
        }
        onSnapshot(snapshot)
    }

    fun onSnapshot(snapshot: BatterySnapshot) {
        lastSnapshot = snapshot
        if (snapshot.isPlugged) {
            val current = active
            if (current != null) {
                finish(
                    current,
                    endedAt = snapshot.timestampMs,
                    endLevel = snapshot.level,
                    endCounter = snapshot.chargeCounterUAh,
                    endEnergy = snapshot.energyCounterNWh,
                )
            }
            suppressAuto = false
            live.setActiveDischarge(null)
            return
        }
        val current = active
        if (current == null) {
            if (!suppressAuto && settingsStore.current.autoDischargeRecord) {
                start(snapshot, manual = false)
            }
            return
        }
        record(current, snapshot)
    }

    /** 实时页“结束本次记录”。 */
    fun finishManually() {
        val current = active ?: return
        val snapshot = lastSnapshot
        finish(
            current,
            endedAt = snapshot?.timestampMs ?: System.currentTimeMillis(),
            endLevel = snapshot?.level ?: current.endLevel,
            endCounter = snapshot?.chargeCounterUAh ?: current.endChargeCounterUAh,
            endEnergy = snapshot?.energyCounterNWh ?: current.endEnergyCounterNWh,
        )
        suppressAuto = true
    }

    /** 实时页“开始记录本次使用”。 */
    fun startManually() {
        val snapshot = lastSnapshot ?: return
        if (snapshot.isPlugged || active != null) return
        suppressAuto = false
        start(snapshot, manual = true)
    }

    fun finishOnServiceStop() {
        val current = active ?: return
        val snapshot = lastSnapshot
        finish(
            current,
            endedAt = snapshot?.timestampMs ?: current.samples.lastOrNull()?.timestampMs
            ?: System.currentTimeMillis(),
            endLevel = snapshot?.level ?: current.endLevel,
            endCounter = snapshot?.chargeCounterUAh ?: current.endChargeCounterUAh,
            endEnergy = snapshot?.energyCounterNWh ?: current.endEnergyCounterNWh,
        )
    }

    fun activeSession(): DischargeSession? = active

    /** 是否允许自动开始（手动结束后会暂时禁止）。 */
    fun isAutoSuppressed(): Boolean = suppressAuto

    private fun start(snapshot: BatterySnapshot, manual: Boolean) {
        val session = DischargeSession(
            id = UUID.randomUUID().toString(),
            startedAt = snapshot.timestampMs,
            startLevel = snapshot.level,
            endLevel = snapshot.level,
            startChargeCounterUAh = snapshot.chargeCounterUAh,
            endChargeCounterUAh = snapshot.chargeCounterUAh,
            startEnergyCounterNWh = snapshot.energyCounterNWh,
            endEnergyCounterNWh = snapshot.energyCounterNWh,
            deviceModel = DeviceProfile.deviceName(),
            manual = manual,
            samples = listOf(snapshot.toSample()),
        )
        active = session
        lastSampleAtMs = snapshot.timestampMs
        lastPersistAtMs = snapshot.timestampMs
        suppressAuto = false
        store.saveActive(session)
        live.setActiveDischarge(session.toActiveInfo())
    }

    private fun record(session: DischargeSession, snapshot: BatterySnapshot) {
        var updated = session.copy(
            endLevel = snapshot.level,
            endChargeCounterUAh = snapshot.chargeCounterUAh ?: session.endChargeCounterUAh,
            endEnergyCounterNWh = snapshot.energyCounterNWh ?: session.endEnergyCounterNWh,
        )
        val intervalMs = settingsStore.current.dischargeSampleIntervalSec * 1000L
        if (lastSampleAtMs == 0L || snapshot.timestampMs - lastSampleAtMs >= intervalMs) {
            updated = updated.copy(samples = (updated.samples + snapshot.toSample()).takeLast(MAX_SAMPLES))
            lastSampleAtMs = snapshot.timestampMs
        }
        active = updated

        // 关机前尽量落盘最后一次记录
        if (snapshot.level <= 1) {
            finish(
                updated,
                endedAt = snapshot.timestampMs,
                endLevel = snapshot.level,
                endCounter = snapshot.chargeCounterUAh,
                endEnergy = snapshot.energyCounterNWh,
            )
            return
        }

        val persistIntervalMs = (settingsStore.current.dischargeSampleIntervalSec * 2_000L)
            .coerceAtLeast(60_000L)
        if (snapshot.timestampMs - lastPersistAtMs >= persistIntervalMs) {
            store.saveActive(updated)
            lastPersistAtMs = snapshot.timestampMs
        }
    }

    private fun finish(
        session: DischargeSession,
        endedAt: Long,
        endLevel: Int,
        endCounter: Long?,
        endEnergy: Long?,
    ) {
        val capacity = settingsStore.current.effectiveCapacityMah
        val drop = (session.startLevel - endLevel).coerceAtLeast(0)
        val durationMs = (endedAt - session.startedAt).coerceAtLeast(0)
        val shouldSave = session.manual || durationMs >= 5 * 60_000L || drop >= 3

        if (shouldSave) {
            val finalized = session.copy(
                endedAt = endedAt,
                endLevel = endLevel.coerceIn(0, 100),
                endChargeCounterUAh = endCounter ?: session.endChargeCounterUAh,
                endEnergyCounterNWh = endEnergy ?: session.endEnergyCounterNWh,
            )
            val metrics = DischargeAnalyzer.analyze(
                samples = finalized.samples,
                startedAt = finalized.startedAt,
                endedAt = endedAt,
                startLevel = finalized.startLevel,
                endLevel = finalized.endLevel,
                startCounterUAh = finalized.startChargeCounterUAh,
                endCounterUAh = finalized.endChargeCounterUAh,
                capacityMah = capacity,
                startEnergyCounterNWh = finalized.startEnergyCounterNWh,
                endEnergyCounterNWh = finalized.endEnergyCounterNWh,
            )
            // 用本次放电的平均功率自动学习系统负载，提升下次充电器输出估算准确度
            val avg = metrics.avgPowerW
            if (settingsStore.current.autoLearnSystemLoad &&
                avg != null && avg.isFinite() && avg in 0.5..6.0 &&
                metrics.durationSec >= 10 * 60
            ) {
                settingsStore.setSystemLoad(avg)
            }
            repository.save(finalized.copy(metrics = metrics))
        }
        store.clearActive()
        active = null
        lastSampleAtMs = 0L
        live.setActiveDischarge(null)
    }

    private fun DischargeSession.toActiveInfo(): ActiveDischargeInfo = ActiveDischargeInfo(
        id = id,
        startedAt = startedAt,
        startLevel = startLevel,
        startChargeCounterUAh = startChargeCounterUAh,
        manual = manual,
    )

    private companion object {
        const val MAX_SAMPLES = 20_000
    }
}
