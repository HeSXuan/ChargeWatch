package com.chargewatch.app.data

import com.chargewatch.app.core.model.DischargeSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 放电记录列表缓存。 */
class DischargeRepository(private val store: DischargeStore) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _sessions = MutableStateFlow<List<DischargeSession>>(emptyList())
    val sessions: StateFlow<List<DischargeSession>> = _sessions.asStateFlow()

    init {
        scope.launch { _sessions.value = store.loadAll() }
    }

    fun save(session: DischargeSession) {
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

    fun find(id: String): DischargeSession? = _sessions.value.firstOrNull { it.id == id }
}
