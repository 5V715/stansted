package dev.silas.infra.server

import dev.silas.Config
import io.ktor.http.CacheControl
import io.ktor.http.content.EntityTagVersion
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.http.content.CompressedFileType
import io.ktor.server.http.content.ETagProvider
import io.ktor.server.http.content.staticResources
import io.ktor.server.plugins.conditionalheaders.ConditionalHeaders
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

private const val ONE_YEAR_IN_SECONDS = 365 * 24 * 60 * 60

/** webpack names the wasm binaries after their content hash, e.g. `6c56c39d16176f79727d.wasm` (or its `.gz` variant) */
private val contentHashedFile = Regex("""[0-9a-f]{16,}\.wasm(\.gz)?""")

/**
 * Serves the admin console (the bundle built by the frontend module).
 *
 * The wasm binaries are several megabytes, so
 * - the gzip variants generated at build time are served to clients that accept them,
 * - content hashed files are cached by the browser for good,
 * - everything else is revalidated with an etag and answered with `304 Not Modified`.
 */
context(config: Config)
fun Application.configureAdminRouting() {
    install(ConditionalHeaders)
    routing {
        // the console loads its files relative to /admin/, so the path without the slash is sent there
        get("/admin") {
            call.respondRedirect("/admin/")
        }
        // with OpenID Connect the console itself is only handed to signed in users, everybody else is sent to the sign in
        when {
            config.auth.isOidcEnabled() -> authenticate(SESSION_OR_LOGIN_AUTHENTICATION) { adminConsole() }
            else -> adminConsole()
        }
    }
}

private fun Route.adminConsole() {
    staticResources("/admin", "static") {
        preCompressed(CompressedFileType.GZIP)
        etag(CachedSha256ETagProvider)
        cacheControl { resource ->
            when {
                contentHashedFile.matches(resource.path.substringAfterLast('/')) -> {
                    listOf(CacheControl.MaxAge(maxAgeSeconds = ONE_YEAR_IN_SECONDS, visibility = CacheControl.Visibility.Public))
                }

                else -> {
                    listOf(CacheControl.NoCache(visibility = null))
                }
            }
        }
    }
}

/** The bundle is immutable while the application runs, so every resource is hashed once. */
private object CachedSha256ETagProvider : ETagProvider {
    private val tags = ConcurrentHashMap<String, EntityTagVersion>()

    override fun provide(resource: Any): EntityTagVersion? =
        (resource as? URL)?.let { url ->
            tags.computeIfAbsent(url.toString()) {
                val digest = MessageDigest.getInstance("SHA-256")
                url.openStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
                }
                EntityTagVersion(digest.digest().joinToString("") { "%02x".format(it) })
            }
        }
}
