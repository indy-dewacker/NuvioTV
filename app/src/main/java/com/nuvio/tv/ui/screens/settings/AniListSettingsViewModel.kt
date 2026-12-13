package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.server.AniListConnectServerHost
import com.nuvio.tv.core.server.AniListConnectStart
import com.nuvio.tv.data.anilist.AniListAuthRepository
import com.nuvio.tv.data.anilist.AniListAuthState
import com.nuvio.tv.data.anilist.AniListSettingsStore
import com.nuvio.tv.data.anilist.AniListWriteQueue
import com.nuvio.tv.data.anilist.DataStoreAniListSettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The QR connect dialog: open while this is non-null. */
data class AniListConnectUiState(
    val serverUrl: String? = null,
    @StringRes val errorRes: Int? = null
)

data class AniListSettingsUiState(
    val authState: AniListAuthState = AniListAuthState.Disconnected,
    val useForAnime: Boolean = DataStoreAniListSettingsStore.DEFAULT_USE_FOR_ANIME,
    val pendingCount: Int = 0,
    val connect: AniListConnectUiState? = null
) {
    /** The "Use AniList for anime" toggle and the account details show once an account is linked. */
    val hasAccount: Boolean get() = authState !is AniListAuthState.Disconnected
}

@HiltViewModel
class AniListSettingsViewModel @Inject constructor(
    private val authRepository: AniListAuthRepository,
    private val settingsStore: AniListSettingsStore,
    writeQueue: AniListWriteQueue,
    private val serverHost: AniListConnectServerHost,
    private val profiles: ProfileManager
) : ViewModel() {
    private val connect = MutableStateFlow<AniListConnectUiState?>(null)
    private var runningServer: AniListConnectStart.Started? = null

    val uiState: StateFlow<AniListSettingsUiState> = combine(
        authRepository.state,
        settingsStore.useAniListForAnime,
        writeQueue.pendingCount,
        connect
    ) { authState, useForAnime, pendingCount, connectState ->
        AniListSettingsUiState(authState, useForAnime, pendingCount, connectState)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AniListSettingsUiState())

    /** Opens the QR dialog and starts the connect page; also how a reconnection starts. */
    fun startConnect() {
        stopServer()
        connect.value = when (val started = serverHost.start(::submitToken)) {
            is AniListConnectStart.Started -> {
                runningServer = started
                AniListConnectUiState(serverUrl = started.url)
            }
            is AniListConnectStart.Failed -> AniListConnectUiState(errorRes = started.messageRes)
        }
    }

    /** Closes the QR dialog; the page stops answering. */
    fun closeConnect() {
        stopServer()
        connect.value = null
    }

    fun setUseForAnime(enabled: Boolean) {
        val profileId = profiles.activeProfileId.value
        viewModelScope.launch { settingsStore.setUseAniListForAnime(profileId, enabled) }
    }

    fun disconnect() {
        val profileId = profiles.activeProfileId.value
        viewModelScope.launch { authRepository.disconnect(profileId) }
    }

    /** Called by the connect page for each posted token. */
    private suspend fun submitToken(token: String): Result<String> {
        val result = authRepository.saveToken(profiles.activeProfileId.value, token)
        result.onSuccess {
            viewModelScope.launch {
                val server = runningServer
                runningServer = null
                connect.value = null
                // Stopping the server at once would cut the success answer still on its way to the phone.
                delay(SUCCESS_RESPONSE_GRACE_MS)
                server?.stop?.invoke()
            }
        }
        return result.map { it.userName }
    }

    private fun stopServer() {
        runningServer?.stop?.invoke()
        runningServer = null
    }

    override fun onCleared() {
        stopServer()
        super.onCleared()
    }

    internal companion object {
        const val SUCCESS_RESPONSE_GRACE_MS = 1_000L
    }
}

/**
 * The token expiry as a long date in [locale], e.g. "1 January 2027" for the UK.
 *
 * The date is taken in UTC, where AniList sets the expiry, so only the locale varies: a device west
 * of UTC would otherwise show the day before.
 */
internal fun formatAniListExpiryDate(
    expiresAtEpochMs: Long,
    locale: Locale = Locale.getDefault()
): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    .withLocale(locale)
    .format(Instant.ofEpochMilli(expiresAtEpochMs).atZone(ZoneOffset.UTC))
