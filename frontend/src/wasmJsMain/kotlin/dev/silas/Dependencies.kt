package dev.silas

import dev.silas.model.Link
import dev.silas.model.NewLink
import dev.silas.model.SessionInfo
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json

interface Dependencies {
    val localization: Localization
    val notification: Notification
    val httpClient: HttpClient
    val linksApi: LinksApi
    val linksStore: LinksStore
    val json: Json
}

interface LinksApi {
    suspend fun getAllLink(): List<Link>

    suspend fun createLink(newLink: NewLink): Link

    suspend fun session(): SessionInfo
}

/** The server refused a request, [message] says why. */
class ApiException(
    val status: Int,
    override val message: String,
) : RuntimeException(message) {
    val isUnauthorized: Boolean get() = status == UNAUTHORIZED

    private companion object {
        const val UNAUTHORIZED = 401
    }
}

interface Localization {
    val reloading: String
    val test: String
    val noInternet: String
    val loading: String
}

interface Notification {
    fun notifyExample()

    fun notifyNoInternet()

    fun notifyReloading()

    fun notifyFailure(message: String)
}

abstract class PopupNotification(
    private val localization: Localization,
) : Notification {
    abstract fun showPopUpMessage(text: String)

    override fun notifyExample() = showPopUpMessage(localization.test)

    override fun notifyNoInternet() = showPopUpMessage(localization.noInternet)

    override fun notifyReloading() = showPopUpMessage(localization.reloading)

    override fun notifyFailure(message: String) = showPopUpMessage(message)
}
