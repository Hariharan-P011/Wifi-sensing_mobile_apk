package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifisensemobile.cloud.CloudBackend
import com.example.wifisensemobile.cloud.CloudController
import com.example.wifisensemobile.cloud.CloudCrypto
import com.example.wifisensemobile.cloud.CloudCryptoException
import com.example.wifisensemobile.cloud.ShareLink
import com.example.wifisensemobile.cloud.InvalidBundleException
import com.example.wifisensemobile.cloud.SurveyBundle
import com.example.wifisensemobile.data.SurveyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShareUiState(val busy: Boolean = false, val link: String? = null, val error: String? = null)

/** Results -> Share link: uploads an encrypted copy of the saved survey and holds the resulting link. */
class ShareViewModel(private val cloud: CloudController, private val surveys: SurveyRepository) : ViewModel() {
    val cloudState = cloud.state
    private val _state = MutableStateFlow(ShareUiState())
    val state: StateFlow<ShareUiState> = _state.asStateFlow()

    fun share(surveyId: Long) {
        if (_state.value.busy) return
        _state.value = ShareUiState(busy = true)
        viewModelScope.launch {
            _state.value = try {
                val syncId = surveys.syncIdOf(surveyId)
                val link = syncId?.let { cloud.share(it) }
                if (link != null) ShareUiState(link = link) else ShareUiState(error = "Could not create the link. Check you are signed in and unlocked.")
            } catch (e: Exception) { ShareUiState(error = "Could not upload: ${e.message?.take(100) ?: "unknown error"}") }
        }
    }
}

sealed interface SharedViewState {
    data object Loading : SharedViewState
    data class Failed(val message: String) : SharedViewState
    data class Loaded(val bundle: SurveyBundle) : SharedViewState
}

/** Opens a `wifisense://s/<id>#k=<key>` link read-only: downloads the ciphertext, decrypts it with the key from the link. Nothing is saved. */
class SharedSurveyViewModel(private val backend: CloudBackend) : ViewModel() {
    private val _state = MutableStateFlow<SharedViewState>(SharedViewState.Loading)
    val state: StateFlow<SharedViewState> = _state.asStateFlow()
    private var opened: String? = null

    fun open(url: String) {
        if (opened == url) return
        opened = url
        _state.value = SharedViewState.Loading
        val link = ShareLink.parse(url)
        if (link == null) { _state.value = SharedViewState.Failed("This link is not valid."); return }
        if (!backend.configured) { _state.value = SharedViewState.Failed("${backend.unavailableText}, so this link cannot be opened."); return }
        viewModelScope.launch {
            _state.value = try {
                val sealed = backend.getShared(link.objectId) ?: return@launch run { _state.value = SharedViewState.Failed("This shared survey was not found. It may have been deleted.") }
                SharedViewState.Loaded(SurveyBundle.decode(CloudCrypto.open(link.key, sealed, link.objectId)))
            } catch (e: InvalidBundleException) { SharedViewState.Failed("This shared survey has invalid data, so it was not opened.")
            } catch (e: CloudCryptoException) { SharedViewState.Failed("Could not unlock this survey. The link may be incomplete.") }
            catch (e: Exception) { SharedViewState.Failed("Could not download it: ${e.message?.take(100) ?: "no connection?"}") }
        }
    }
}
