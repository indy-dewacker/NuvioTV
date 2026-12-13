package com.nuvio.tv.core.server

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.nuvio.tv.R
import fi.iki.elonen.NanoHTTPD
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.runBlocking

/**
 * Serves the phone page that connects AniList: AniList has no device-code flow, so the phone opens
 * AniList's implicit-grant page and pastes the token it shows back here.
 *
 * [submitToken] saves the token and answers with the AniList user name. Posts are handled one at a
 * time, and a token that was already saved answers with success again without a second save, so a
 * double submit connects the account once.
 */
class AniListConnectServer(
    private val clientId: String,
    private val submitToken: suspend (String) -> Result<String>,
    private val context: Context? = null,
    port: Int = 8091
) : NanoHTTPD(port) {
    private val gson = Gson()
    private val bodyMapType = object : TypeToken<Map<String, Any?>>() {}.type
    private val lock = Any()
    private var savedToken: String? = null
    private var savedUserName: String? = null

    override fun serve(session: IHTTPSession): Response = when {
        session.method == Method.GET && session.uri == "/" -> newFixedLengthResponse(
            Response.Status.OK,
            "text/html; charset=utf-8",
            AniListConnectWebPage.html(context, authorizeUrl(clientId))
        )
        session.method == Method.POST && session.uri == "/api/token" -> handleToken(session)
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
    }

    private fun handleToken(session: IHTTPSession): Response {
        val body = readUtf8Body(session)
        val token = runCatching { gson.fromJson<Map<String, Any?>>(body, bodyMapType) }
            .getOrNull()
            ?.get("token") as? String
        val trimmed = token.orEmpty().trim()
        if (trimmed.isEmpty()) {
            return errorResponse(
                context?.getString(R.string.anilist_connect_error_empty) ?: "Paste the token from AniList first."
            )
        }
        synchronized(lock) {
            if (trimmed == savedToken) return successResponse(savedUserName.orEmpty())
            val result = runBlocking { submitToken(trimmed) }
            return result.fold(
                onSuccess = { userName ->
                    savedToken = trimmed
                    savedUserName = userName
                    successResponse(userName)
                },
                onFailure = { error ->
                    val reason = error.message ?: error.javaClass.simpleName
                    errorResponse(
                        context?.getString(R.string.anilist_connect_error_failed, reason)
                            ?: "Could not connect AniList: $reason"
                    )
                }
            )
        }
    }

    private fun successResponse(userName: String): Response {
        val message = context?.getString(R.string.anilist_connect_success, userName)
            ?: "Connected as $userName. You can close this page."
        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json; charset=utf-8",
            gson.toJson(mapOf("status" to "connected", "userName" to userName, "message" to message))
        )
    }

    private fun errorResponse(message: String): Response =
        newFixedLengthResponse(
            Response.Status.BAD_REQUEST,
            "application/json; charset=utf-8",
            gson.toJson(mapOf("error" to message))
        )

    private fun readUtf8Body(session: IHTTPSession): String {
        val length = session.headers["content-length"]?.toIntOrNull() ?: return ""
        if (length <= 0) return ""
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = session.inputStream.read(buffer, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return String(buffer, 0, offset, StandardCharsets.UTF_8)
    }

    companion object {
        fun authorizeUrl(clientId: String): String =
            "https://anilist.co/api/v2/oauth/authorize?client_id=" +
                URLEncoder.encode(clientId, StandardCharsets.UTF_8.name()) +
                "&response_type=token"

        fun startOnAvailablePort(
            clientId: String,
            submitToken: suspend (String) -> Result<String>,
            context: Context? = null,
            startPort: Int = 8091,
            maxAttempts: Int = 10
        ): AniListConnectServer? {
            for (port in startPort until startPort + maxAttempts) {
                try {
                    val server = AniListConnectServer(clientId, submitToken, context, port)
                    server.start(SOCKET_READ_TIMEOUT, false)
                    return server
                } catch (_: Exception) {
                }
            }
            return null
        }
    }
}
