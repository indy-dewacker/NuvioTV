package com.nuvio.tv.core.server

import android.content.Context
import androidx.annotation.StringRes
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

sealed interface AniListConnectStart {
    /** The page is served at [url] until [stop] is called. */
    data class Started(val url: String, val stop: () -> Unit) : AniListConnectStart
    data class Failed(@StringRes val messageRes: Int) : AniListConnectStart
}

/** Starts the AniList connect page on the local network. */
fun interface AniListConnectServerHost {
    fun start(submitToken: suspend (String) -> Result<String>): AniListConnectStart
}

class LocalAniListConnectServerHost @Inject constructor(
    @ApplicationContext private val context: Context
) : AniListConnectServerHost {
    override fun start(submitToken: suspend (String) -> Result<String>): AniListConnectStart {
        val ip = DeviceIpAddress.get(context) ?: return AniListConnectStart.Failed(R.string.error_network_required)
        val server = AniListConnectServer.startOnAvailablePort(
            clientId = BuildConfig.ANILIST_CLIENT_ID,
            submitToken = submitToken,
            context = context
        ) ?: return AniListConnectStart.Failed(R.string.error_server_ports_unavailable)
        return AniListConnectStart.Started(
            url = "http://$ip:${server.listeningPort}/",
            stop = server::stop
        )
    }
}
