package com.example.installer

import com.example.data.model.InstallPhase
import com.example.data.model.InstallProgressState
import com.example.data.model.LogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide reactive holder connecting Foreground Service, Root/Shizuku installers,
 * LogcatMonitor, UI ViewModels, Widget, and Quick Settings Tile.
 */
object InstallSessionHolder {

    private const val MAX_LOGS = 600

    private val _progress = MutableStateFlow(InstallProgressState())
    val progress: StateFlow<InstallProgressState> = _progress.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _lastKnownStatusText = MutableStateFlow("Host OS Active")
    val lastKnownStatusText: StateFlow<String> = _lastKnownStatusText.asStateFlow()

    private val _lastKnownModeLabel = MutableStateFlow("ADB")
    val lastKnownModeLabel: StateFlow<String> = _lastKnownModeLabel.asStateFlow()

    fun updateProgress(transform: (InstallProgressState) -> InstallProgressState) {
        _progress.update(transform)
    }

    fun setIdle() {
        _progress.value = InstallProgressState(phase = InstallPhase.IDLE, isRunning = false)
    }

    fun addLog(level: String, tag: String, message: String, isDsuRelevant: Boolean = true) {
        val entry = LogEntry(
            timestampMillis = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
            isDsuRelevant = isDsuRelevant
        )
        _logs.update { current ->
            if (current.size >= MAX_LOGS) current.drop(current.size - MAX_LOGS + 1) + entry
            else current + entry
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun updateWidgetSnapshot(statusText: String, modeLabel: String) {
        _lastKnownStatusText.value = statusText
        _lastKnownModeLabel.value = modeLabel
    }
}
