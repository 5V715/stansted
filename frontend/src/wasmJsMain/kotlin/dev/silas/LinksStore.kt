package dev.silas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.silas.model.Link
import dev.silas.model.NewLink
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/** Holds the links shown by the console and keeps them in sync with the server. */
class LinksStore(
    private val api: LinksApi,
    private val httpClient: HttpClient,
    private val notification: Notification,
) {
    var links by mutableStateOf(emptyList<Link>())
        private set

    var loaded by mutableStateOf(false)
        private set

    suspend fun refresh() {
        links = api.getAllLink()
        loaded = true
    }

    suspend fun create(newLink: NewLink): Link = api.createLink(newLink).also { refresh() }

    /**
     * Loads the links and reloads them whenever the server announces a change.
     * A lost connection is re-established with an increasing delay.
     */
    suspend fun sync(): Nothing {
        var failures = 0
        while (true) {
            try {
                refresh()
                httpClient.webSocket(updateUrl()) {
                    failures = 0
                    for (frame in incoming) {
                        // a notification only says "something changed", so a burst of them needs a single reload
                        while (incoming.tryReceive().isSuccess) {
                            continue
                        }
                        refresh()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (failures == 0) notification.notifyNoInternet()
            }
            failures++
            delay(minOf(failures, MAX_RECONNECT_DELAY_SECONDS).seconds)
        }
    }

    private fun updateUrl(): String {
        val scheme = if (window.location.protocol == "https:") "wss" else "ws"
        return "$scheme://${window.location.host}/update"
    }

    private companion object {
        const val MAX_RECONNECT_DELAY_SECONDS = 30
    }
}
