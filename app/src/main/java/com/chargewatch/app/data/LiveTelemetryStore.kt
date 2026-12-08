package com.chargewatch.app.data

import com.chargewatch.app.core.model.ActiveDischargeInfo
import com.chargewatch.app.core.model.ActiveSessionInfo
import com.chargewatch.app.core.model.BatterySnapshot
import com.chargewatch.app.core.model.ChargingSession
import com.chargewatch.app.core.model.LiveUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 前台服务与 UI 之间的实时数据总线（同进程 StateFlow）。 */
class LiveTelemetryStore {

    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var lastPointAtMs = 0L

    @Synchronized
    fun pushSnapshot(snapshot: BatterySnapshot) {
        val point = snapshot.toSample()
        val now = point.timestampMs
        val shouldAppend = now - lastPointAtMs >= 900L
        if (shouldAppend) lastPointAtMs = now
        _state.update { old ->
            val points = if (shouldAppend || old.points.isEmpty()) {
                (old.points + point).takeLast(MAX_POINTS)
            } else {
                old.points.dropLast(1) + point
            }
            old.copy(snapshot = snapshot, points = points, serviceRunning = true)
        }
    }

    fun setServiceRunning(running: Boolean) {
        _state.update { it.copy(serviceRunning = running) }
    }

    fun setActive(info: ActiveSessionInfo?) {
        _state.update { it.copy(activeSession = info) }
    }

    fun setActiveDischarge(info: ActiveDischargeInfo?) {
        _state.update { it.copy(activeDischarge = info) }
    }

    fun setLatestReport(session: ChargingSession) {
        _state.update { it.copy(latestReport = session, reportNonce = it.reportNonce + 1) }
    }

    fun clear() {
        lastPointAtMs = 0L
        _state.value = LiveUiState()
    }

    private companion object {
        const val MAX_POINTS = 240
    }
}
