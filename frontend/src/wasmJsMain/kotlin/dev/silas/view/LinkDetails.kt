package dev.silas.view

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.silas.model.Hit
import dev.silas.model.HitInfo
import dev.silas.model.Link
import dev.silas.model.Location
import dev.silas.model.ranked
import dev.silas.util.formatTimestamp
import dev.silas.util.relativeTime

/** `true` inside the phone layout: properties stack their label above the value and breakdowns take the full width. */
val LocalNarrowLayout = compositionLocalOf { false }

private val labelWidth = 150.dp
private val breakdownWidth = 250.dp

/**
 * Everything that is known about a link: its own properties, a summary of who followed it
 * and every single hit with the request headers it arrived with.
 */
@Composable
fun LinkDetailsView(
    link: Link,
    origin: String,
    onCopy: (String) -> Unit,
) {
    val shortLink = "$origin/${link.shortUrl}"
    val infos = remember(link.hits) { link.hits.map(::HitInfo) }
    val expanded = remember(link.id) { mutableStateMapOf<String, Boolean>() }
    val uriHandler = LocalUriHandler.current
    // newest first, so counting down gives every hit a number that stays the same when new ones arrive
    val hitKeys = remember(link.hits) { link.hits.indices.map { "${link.hits.size - it}" } }

    SelectionContainer {
        LazyColumn(
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.widthIn(max = 1100.dp),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("/${link.shortUrl}", style = MaterialTheme.typography.headlineMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onCopy(shortLink) }) { Text("Copy short link") }
                        OutlinedButton(onClick = { uriHandler.openUri(link.fullUrl) }) { Text("Open target") }
                    }
                }
            }
            item(key = "link") { LinkCard(link, shortLink, infos) }
            if (link.hits.isNotEmpty()) {
                item(key = "visitors") { VisitorsCard(link.hits, infos) }
            }
            item(key = "hits-title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hits", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (link.hits.isNotEmpty()) {
                        val allExpanded = hitKeys.all { expanded[it] == true }
                        TextButton(onClick = { hitKeys.forEach { expanded[it] = !allExpanded } }) {
                            Text(if (allExpanded) "Collapse all" else "Expand all")
                        }
                    }
                }
            }
            if (link.hits.isEmpty()) {
                item(key = "no-hits") {
                    Text(
                        "Nobody followed this link yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(link.hits, key = { index, _ -> hitKeys[index] }) { index, hit ->
                val key = hitKeys[index]
                HitCard(
                    number = key,
                    hit = hit,
                    info = infos[index],
                    expanded = expanded[key] == true,
                    onToggle = { expanded[key] = expanded[key] != true },
                )
            }
        }
    }
}

@Composable
internal fun LinkCard(
    link: Link,
    shortLink: String,
    infos: List<HitInfo>,
) {
    Section("Link") {
        Property("Short link", shortLink, monospace = true)
        Property("Target", link.fullUrl, monospace = true)
        Property("Created", formatTimestamp(link.createdAt), relativeTime(link.createdAt))
        Property("Hits", link.hits.size.toString(), uniqueVisitors(infos))
        link.hits.firstOrNull()?.let { Property("Last hit", formatTimestamp(it.createdAt), relativeTime(it.createdAt)) }
        link.hits.lastOrNull()?.takeIf { link.hits.size > 1 }?.let {
            Property("First hit", formatTimestamp(it.createdAt), relativeTime(it.createdAt))
        }
        Property("Id", link.id, monospace = true)
    }
}

internal fun uniqueVisitors(infos: List<HitInfo>): String? =
    infos
        .mapNotNull { it.address }
        .distinct()
        .size
        .takeIf { it > 0 }
        ?.let { if (it == 1) "from 1 address" else "from $it addresses" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisitorsCard(
    hits: List<Hit>,
    infos: List<HitInfo>,
) {
    val locations = remember(hits) { hits.mapNotNull { it.location } }
    val uriHandler = LocalUriHandler.current
    Section("Visitors") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (locations.isNotEmpty()) {
                val countryCodes = locations.mapNotNull { location -> location.country?.let { it to location.countryCode } }.toMap()
                Breakdown("Countries", hits.map { it.location?.country ?: "Unknown" }.ranked(limit = 8), hits.size) {
                    Flag(countryCodes[it])
                }
                if (locations.any { it.city != null }) {
                    Breakdown("Cities", hits.map { it.location?.place ?: "Unknown" }.ranked(), hits.size)
                }
                if (locations.any { it.network != null }) {
                    Breakdown("Networks", hits.map { it.location?.network ?: "Unknown" }.ranked(), hits.size)
                }
            }
            Breakdown("Browsers", infos.map { it.userAgent.browser }.ranked(), infos.size)
            Breakdown("Operating systems", infos.map { it.userAgent.os }.ranked(), infos.size)
            Breakdown("Devices", infos.map { it.userAgent.device.label }.ranked(), infos.size)
            Breakdown("Referrers", infos.map { it.referrer ?: "Direct" }.ranked(), infos.size)
            Breakdown("Languages", infos.map { it.language ?: "Unknown" }.ranked(), infos.size)
        }
        if (locations.isNotEmpty()) {
            // the attribution the CC BY licence of the database asks for
            Text(
                "IP Geolocation by DB-IP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { uriHandler.openUri("https://db-ip.com") },
            )
        }
    }
}

/** A ranked list of values with the share each one has of [total]. */
@Composable
private fun Breakdown(
    title: String,
    ranking: List<Pair<String, Int>>,
    total: Int,
    leading: @Composable (String) -> Unit = {},
) {
    val width = if (LocalNarrowLayout.current) Modifier.fillMaxWidth() else Modifier.width(breakdownWidth)
    Column(modifier = width, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ranking.forEach { (value, count) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    leading(value)
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$count · ${count * 100 / total}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { count.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                    drawStopIndicator = {},
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HitCard(
    number: String,
    hit: Hit,
    info: HitInfo,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "#$number",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Flag(hit.location?.countryCode)
                Text(formatTimestamp(hit.createdAt), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(hit.location?.place, relativeTime(hit.createdAt)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (expanded) "Hide details" else "Details",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(info.userAgent.browser)
                if (info.userAgent.os != "Unknown") Pill(info.userAgent.os)
                Pill(info.userAgent.device.label)
                Pill(info.referrer?.let { "via $it" } ?: "Direct")
                info.address?.let { Pill(it) }
                hit.location?.network?.let { Pill(it) }
                info.language?.let { Pill(it) }
            }
        }
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                hit.location?.let { location ->
                    GroupTitle("Location")
                    LocationProperties(location, info.address)
                    GroupTitle("Request headers")
                }
                hit.data.entries.sortedBy { it.key.lowercase() }.forEach { (name, values) ->
                    Property(name, values.joinToString("\n"), monospace = true)
                }
            }
        }
    }
}

/** What the geolocation databases say about the address of a hit. */
@Composable
internal fun LocationProperties(
    location: Location,
    address: String?,
) {
    location.country?.let { country ->
        Property("Country", listOfNotNull(country, location.countryCode?.let { "($it)" }).joinToString(" "), location.continent)
    }
    location.region?.let { Property("Region", it) }
    location.city?.let { Property("City", it, "estimated from the address") }
    val latitude = location.latitude
    val longitude = location.longitude
    if (latitude != null && longitude != null) {
        Property("Coordinates", "$latitude, $longitude", "centre of the estimated area, not the visitor's position", monospace = true)
    }
    location.network?.let { Property("Network", it, location.asn?.let { asn -> "AS$asn" }) }
    address?.let { Property("Address", it, monospace = true) }
}

@Composable
internal fun GroupTitle(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A titled card that groups related properties. */
@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** One `label: value` line, optionally with a quieter remark behind the value. On narrow screens the label sits above the value. */
@Composable
internal fun Property(
    label: String,
    value: String,
    remark: String? = null,
    monospace: Boolean = false,
) {
    val labelText: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            label,
            style = if (LocalNarrowLayout.current) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    }
    val valueText: @Composable () -> Unit = {
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (monospace) FontFamily.Monospace else null,
        )
        if (!remark.isNullOrBlank()) {
            Text(remark, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (LocalNarrowLayout.current) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            labelText(Modifier)
            valueText()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            labelText(Modifier.width(labelWidth))
            Column(Modifier.weight(1f)) {
                valueText()
            }
        }
    }
}
