package com.goodtunnel.app.vpn

import com.goodtunnel.app.diagnostics.DiagnosticCategory
import com.goodtunnel.app.diagnostics.DiagnosticEvent
import com.goodtunnel.app.diagnostics.DiagnosticLevel
import com.goodtunnel.app.diagnostics.DiagnosticSanitizer
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object VpnStateHolder {
    private const val MAX_EVENTS = 200

    private val eventIdGenerator = AtomicLong(1L)

    private val _state = MutableStateFlow<VpnState>(VpnState.Disconnected)
    val state: StateFlow<VpnState> = _state.asStateFlow()

    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events: StateFlow<List<DiagnosticEvent>> = _events.asStateFlow()

    private val _isAnotherVpnActive = MutableStateFlow(false)
    val isAnotherVpnActive: StateFlow<Boolean> = _isAnotherVpnActive.asStateFlow()

    fun updateState(newState: VpnState) {
        _state.value = newState
    }

    fun setAnotherVpnActive(active: Boolean) {
        _isAnotherVpnActive.value = active
    }

    fun logEvent(
        level: DiagnosticLevel,
        category: DiagnosticCategory,
        code: String,
        message: String,
        metadata: Map<String, String> = emptyMap()
    ) {
        val event = DiagnosticEvent(
            id = eventIdGenerator.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            level = level,
            category = category,
            code = code,
            message = DiagnosticSanitizer.sanitizeText(message),
            metadata = DiagnosticSanitizer.sanitizeMetadata(metadata)
        )
        _events.update { current ->
            (current + event).takeLast(MAX_EVENTS)
        }
    }

    fun clearEvents() {
        _events.value = emptyList()
    }
}
