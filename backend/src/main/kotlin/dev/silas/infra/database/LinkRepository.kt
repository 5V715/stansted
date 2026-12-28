package dev.silas.infra.database

import dev.silas.JooqDslAccess
import dev.silas.JsonSerializationAccess
import dev.silas.domain.Hit
import dev.silas.domain.Link
import dev.silas.stansted.db.model.Tables.HITS
import dev.silas.stansted.db.model.Tables.LINKS
import io.r2dbc.spi.R2dbcDataIntegrityViolationException
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.jooq.JSONB
import org.jooq.Records
import org.jooq.exception.IntegrityConstraintViolationException
import org.jooq.impl.DSL
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

class LinkRepository {
    data class NewLink(
        val shortUrl: String,
        val fullUrl: String,
    )

    /** Thrown by [insert] when the short url is already taken. */
    class ShortUrlTakenException(
        shortUrl: String,
        cause: Throwable,
    ) : RuntimeException("short url '$shortUrl' is already taken", cause)

    context(db: JooqDslAccess)
    suspend fun insert(link: NewLink): Link =
        try {
            Mono
                .from(
                    db.dslContext
                        .insertInto(LINKS)
                        .columns(LINKS.SHORT_URL, LINKS.FULL_URL)
                        .values(link.shortUrl, link.fullUrl)
                        .returning(),
                ).map { record ->
                    Link(
                        id = record.id,
                        shortUrl = record.shortUrl,
                        fullUrl = record.fullUrl,
                        createdAt = record.createdAt,
                        hits = emptyList(),
                    )
                }.awaitSingle()
        } catch (e: Exception) {
            throw if (e.isIntegrityViolation()) ShortUrlTakenException(link.shortUrl, e) else e
        }

    /** All links, newest first, each with its hits, newest first. */
    context(db: JooqDslAccess, serialization: JsonSerializationAccess)
    suspend fun getAll(): List<Link> =
        Flux
            .from(
                db.dslContext
                    .select(
                        LINKS.ID,
                        LINKS.SHORT_URL,
                        LINKS.FULL_URL,
                        LINKS.CREATED_AT,
                        DSL
                            .multiset(
                                DSL
                                    .select(HITS.CREATED_AT, HITS.DATA)
                                    .from(HITS)
                                    .where(HITS.LINK_ID.eq(LINKS.ID))
                                    .orderBy(HITS.CREATED_AT.desc()),
                            ).convertFrom { hits ->
                                hits.map(
                                    Records.mapping { createdAt, data ->
                                        Hit(serialization.json.decodeFromString(data.data()), createdAt)
                                    },
                                )
                            },
                    ).from(LINKS)
                    .orderBy(LINKS.CREATED_AT.desc()),
            ).map { (id, shortUrl, fullUrl, createdAt, hits) ->
                Link(
                    id = id,
                    shortUrl = shortUrl,
                    fullUrl = fullUrl,
                    createdAt = createdAt,
                    hits = hits,
                )
            }.collectList()
            .awaitSingle()

    /**
     * Records a hit for [shortUrl] and returns the url to redirect to, or `null` if there is no such link.
     *
     * This is the hot path of the service, so it is a single statement:
     * `insert into hits .. select .. from links where short_url = ? returning (the link's full url)`.
     */
    context(db: JooqDslAccess, serialization: JsonSerializationAccess)
    suspend fun findAndHit(
        shortUrl: String,
        data: Map<String, List<String>>,
    ): String? =
        Mono
            .from(
                db.dslContext
                    .insertInto(HITS, HITS.LINK_ID, HITS.DATA)
                    .select(
                        DSL
                            .select(LINKS.ID, DSL.value(JSONB.valueOf(serialization.json.encodeToString(data)), HITS.DATA))
                            .from(LINKS)
                            .where(LINKS.SHORT_URL.eq(shortUrl)),
                    ).returningResult(
                        DSL.field(DSL.select(LINKS.FULL_URL).from(LINKS).where(LINKS.ID.eq(HITS.LINK_ID))),
                    ),
            ).map { it.value1() }
            .awaitSingleOrNull()

    private fun Throwable.isIntegrityViolation(): Boolean =
        generateSequence(this) { it.cause }
            .any { it is IntegrityConstraintViolationException || it is R2dbcDataIntegrityViolationException }
}
