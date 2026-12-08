package com.chargewatch.app.data

import com.chargewatch.app.core.model.ChargingSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 会话列表的内存缓存 + 持久化门面。 */
class SessionRepository(private val store: SessionStore) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessions = MutableStateFlow<List<ChargingSession>>(emptyList())
    val sessions: StateFlow<List<ChargingSession>> = _sessions.asStateFlow()

    init {
        scope.launch {
            _sessions.value = store.loadAll()
        }
    }

    fun save(session: ChargingSession) {
        store.save(session)
        _sessions.update { list ->
            (list.filterNot { it.id == session.id } + session).sortedByDescending { it.startedAt }
        }
    }

    fun delete(id: String) {
        scope.launch {
            store.delete(id)
            _sessions.update { list -> list.filterNot { it.id == id } }
        }
    }

    fun clearAll() {
        scope.launch {
            store.clearAll()
            _sessions.value = emptyList()
        }
    }

    suspend fun refreshNow() {
        _sessions.value = store.loadAll()
    }

    fun find(id: String): ChargingSession? = _sessions.value.firstOrNull { it.id == id }

    fun totalSizeBytes(): Long = store.totalSizeBytes()
}
