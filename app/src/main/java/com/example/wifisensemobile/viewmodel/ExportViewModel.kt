package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifisensemobile.database.DiagnosisDao
import com.example.wifisensemobile.export.ExportKind
import com.example.wifisensemobile.export.ExportOptions
import com.example.wifisensemobile.export.ExportService
import com.example.wifisensemobile.export.ExportedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExportUiState(
    val hideAddresses: Boolean = true,
    val label: String = "",
    /** Layer ids to include; empty = just the signal map. */
    val layers: Set<String> = setOf(LAYER_HOTSPOT),
    val busy: Boolean = false,
    val error: String? = null,
    val files: List<ExportedFile> = emptyList()
)

/** Results -> Export: options, creating the files, and handing them to the share sheet (the screen does the sharing). */
class ExportViewModel(private val service: ExportService, private val diagnoses: DiagnosisDao) : ViewModel() {
    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    fun setHide(v: Boolean) = _state.update { it.copy(hideAddresses = v) }
    fun setLabel(v: String) = _state.update { it.copy(label = v.take(60)) }
    fun toggleLayer(id: String) = _state.update { it.copy(layers = if (id in it.layers) it.layers - id else it.layers + id) }

    fun create(kind: ExportKind, survey: SurveyUiState) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val o = _state.value
            try {
                val made = service.create(kind, survey, diagnoses.latest(), ExportOptions(o.hideAddresses, o.label, o.layers.toList()))
                _state.update { it.copy(busy = false, files = it.files + made) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = "Could not create the ${kind.label.lowercase()}: ${e.message ?: "unknown error"}") }
            }
        }
    }

    fun uri(file: java.io.File) = service.uri(file)
}
