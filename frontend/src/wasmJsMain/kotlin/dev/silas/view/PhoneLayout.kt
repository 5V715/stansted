package dev.silas.view

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.silas.model.Hit
import dev.silas.model.HitInfo
import dev.silas.model.Link
import dev.silas.util.formatTimestamp
import dev.silas.util.relativeTime

/** The first screen on a phone: all links, searchable, with the button to create one in reach of the thumb. */
@Composable
fun PhoneLinkList(
    links: List<Link>,
    onSelect: (Link) -> Unit,
    onCreate: () -> Unit,
    onReload: () -> Unit,
    user: String? = null,
    onSignOut: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val shown =
        remember(links, query) {
            val words = query.trim()
            if (words.isEmpty()) links else links.filter { it.shortUrl.contains(words, true) || it.fullUrl.contains(words, true) }
        }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("stansted", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onReload) {
                    Icon(Icons.Reload, contentDescription = "Reload", tint = MaterialTheme.colorScheme.primary)
                }
            }
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search links") },
                leadingIcon = { Icon(Icons.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors =
                    TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Text(
                text =
                    when {
                        shown.size != links.size -> "${shown.size} of ${links.size} links"
                        links.size == 1 -> "1 link"
                        else -> "${links.size} links"
                    },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                // room at the end so that the floating button never covers the last link
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shown, key = { it.id }) { link ->
                    PhoneLinkRow(link, onClick = { onSelect(link) })
                }
            }
            if (user != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Signed in as $user",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (onSignOut != null) {
                        TextButton(onClick = onSignOut) { Text("Sign out") }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = onCreate,
            icon = { Icon(Icons.Add, contentDescription = null) },
            text = { Text("New link") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = if (user != null) 64.dp else 24.dp),
        )
    }
}

@Composable
private fun PhoneLinkRow(
    link: Link,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val countries =
        remember(link.hits) {
            link.hits
                .mapNotNull { it.location?.countryCode }
                .distinct()
                .size
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("/${link.shortUrl}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                link.fullUrl,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    when (val last = link.hits.firstOrNull()) {
                        null -> {
                            "No hits yet"
                        }

                        else -> {
                            listOfNotNull(
                                "Last hit ${relativeTime(last.createdAt)}",
                                countries.takeIf { it > 0 }?.let { if (it == 1) "1 country" else "$it countries" },
                            ).joinToString(" · ")
                        }
                    },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(link.hits.size.toString(), style = MaterialTheme.typography.titleLarge)
            Text(if (link.hits.size == 1) "hit" else "hits", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

/** Title bar of a phone screen that was reached from the list: back, what it is about, and its actions. */
@Composable
fun PhoneTopBar(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Back, contentDescription = "Back to all links")
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

private val tabs = listOf("Overview", "Visitors", "Hits")

/**
 * A link on a phone: instead of one long page its properties, the visitor summary and the hits are tabs,
 * and a single hit opens in a sheet over the list of hits.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneLinkDetails(
    link: Link,
    origin: String,
    onBack: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val shortLink = "$origin/${link.shortUrl}"
    val infos = remember(link.hits) { link.hits.map(::HitInfo) }
    val uriHandler = LocalUriHandler.current
    var selectedTab by remember(link.id) { mutableIntStateOf(0) }
    // hits are numbered from the oldest, so the number of an open hit stays the same when new ones arrive
    var openHit by remember(link.id) { mutableStateOf<Int?>(null) }

    CompositionLocalProvider(LocalNarrowLayout provides true) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            PhoneTopBar(title = "/${link.shortUrl}", subtitle = link.fullUrl.substringAfter("://"), onBack = onBack) {
                IconButton(onClick = { onCopy(shortLink) }) {
                    Icon(Icons.Copy, contentDescription = "Copy short link", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { uriHandler.openUri(link.fullUrl) }) {
                    Icon(Icons.OpenExternal, contentDescription = "Open target", tint = MaterialTheme.colorScheme.primary)
                }
            }
            PrimaryTabRow(selectedTabIndex = selectedTab, containerColor = MaterialTheme.colorScheme.background) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(if (index == 2) "$title · ${link.hits.size}" else title) },
                    )
                }
            }
            when (selectedTab) {
                0 -> {
                    SelectionContainer {
                        Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val countries =
                                    link.hits
                                        .mapNotNull { it.location?.countryCode }
                                        .distinct()
                                        .size
                                StatTile(
                                    link.hits.size.toString(),
                                    uniqueVisitors(infos)?.let { "hits $it" } ?: "hits",
                                    Modifier.weight(1f),
                                )
                                if (countries > 0) {
                                    StatTile(countries.toString(), if (countries == 1) "country" else "countries", Modifier.weight(1f))
                                }
                            }
                            LinkCard(link, shortLink, infos)
                        }
                    }
                }

                1 -> {
                    when {
                        link.hits.isEmpty() -> {
                            EmptyState("No visitors yet", "Nobody followed this link yet.")
                        }

                        else -> {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                                VisitorsCard(link.hits, infos)
                            }
                        }
                    }
                }

                else -> {
                    when {
                        link.hits.isEmpty() -> {
                            EmptyState("No hits yet", "Nobody followed this link yet.")
                        }

                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                itemsIndexed(link.hits, key = { index, _ -> link.hits.size - index }) { index, hit ->
                                    PhoneHitRow(hit, infos[index], onClick = { openHit = link.hits.size - index })
                                }
                            }
                        }
                    }
                }
            }
        }

        val number = openHit
        val index = number?.let { link.hits.size - it }
        if (number != null && index != null && index in link.hits.indices) {
            ModalBottomSheet(onDismissRequest = { openHit = null }) {
                PhoneHitSheet(number, link.hits[index], infos[index])
            }
        }
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(14.dp), modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One hit in the list: where from, with what, and when. Everything else is in the sheet. */
@Composable
private fun PhoneHitRow(
    hit: Hit,
    info: HitInfo,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Flag(hit.location?.countryCode)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                hit.location?.place ?: info.address ?: "Unknown place",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                clientSummary(info),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(relativeTime(hit.createdAt), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}

private fun clientSummary(info: HitInfo): String =
    listOfNotNull(
        info.userAgent.browser,
        info.userAgent.os.takeIf { it != "Unknown" },
        info.referrer?.let { "via $it" },
    ).joinToString(" · ")

/** Everything about one hit: the labels, where it came from and the request headers it arrived with. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneHitSheet(
    number: Int,
    hit: Hit,
    info: HitInfo,
) {
    SelectionContainer {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Flag(hit.location?.countryCode, Modifier.size(width = 36.dp, height = 24.dp))
                Column {
                    Text(hit.location?.place ?: info.address ?: "Unknown place", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Hit #$number · ${formatTimestamp(hit.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(info.userAgent.browser)
                if (info.userAgent.os != "Unknown") Pill(info.userAgent.os)
                Pill(info.userAgent.device.label)
                Pill(info.referrer?.let { "via $it" } ?: "Direct")
                info.language?.let { Pill(it) }
            }
            hit.location?.let { location ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GroupTitle("Location")
                LocationProperties(location, info.address)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            GroupTitle("Request headers")
            hit.data.entries.sortedBy { it.key.lowercase() }.forEach { (name, values) ->
                Property(name, values.joinToString("\n"), monospace = true)
            }
        }
    }
}
