package dev.silas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.silas.model.NewLink
import dev.silas.util.copyToClipboard
import dev.silas.util.navigateTo
import dev.silas.util.pageOrigin
import dev.silas.view.CreateLinkView
import dev.silas.view.EmptyState
import dev.silas.view.LinkDetailsView
import dev.silas.view.LinkList
import dev.silas.view.LoadingScreen
import kotlinx.coroutines.launch

sealed interface DetailElement {
    data class LinkElement(
        val id: String,
    ) : DetailElement

    data object CreateElement : DetailElement
}

private val sidebarWidth = 320.dp

/** Below this width the list and the details are shown one at a time instead of side by side. */
private val compactWidth = 760.dp

@Composable
fun MainView(dependencies: Dependencies) {
    val store = dependencies.linksStore
    val notification = dependencies.notification
    val scope = rememberCoroutineScope()
    val origin = remember { pageOrigin() }
    var selectedElement by remember { mutableStateOf<DetailElement?>(null) }

    LaunchedEffect(store) {
        store.sync()
    }

    if (!store.loaded) {
        LoadingScreen(dependencies.localization.loading)
        return
    }

    val list: @Composable (Modifier) -> Unit = { modifier ->
        LinkList(
            links = store.links,
            selectedId = (selectedElement as? DetailElement.LinkElement)?.id,
            onSelect = { selectedElement = DetailElement.LinkElement(it.id) },
            onCreate = { selectedElement = DetailElement.CreateElement },
            onReload = {
                notification.notifyReloading()
                scope.launch {
                    runCatching { store.refresh() }.onFailure { notification.notifyNoInternet() }
                }
            },
            modifier = modifier,
            user = store.session?.user,
            onSignOut = store.session?.logoutUrl?.let { logoutUrl -> { navigateTo(logoutUrl) } },
        )
    }
    val details: @Composable () -> Unit = {
        when (val selected = selectedElement) {
            is DetailElement.LinkElement -> {
                // looked up by id, so the details follow every reload of the list
                when (val link = store.links.firstOrNull { it.id == selected.id }) {
                    null -> {
                        EmptyState("This link is gone", "It was removed while you were looking at it.")
                    }

                    else -> {
                        LinkDetailsView(link, origin) { text ->
                            notification.notifyFailure(if (copyToClipboard(text)) "Copied $text" else "Copying needs https or localhost")
                        }
                    }
                }
            }

            DetailElement.CreateElement -> {
                CreateLinkView(origin) { fullUrl, shortUrl ->
                    scope.launch {
                        try {
                            val created = store.create(NewLink(shortUrl.ifBlank { null }, fullUrl))
                            selectedElement = DetailElement.LinkElement(created.id)
                        } catch (e: ApiException) {
                            notification.notifyFailure(e.message)
                        }
                    }
                }
            }

            null -> {
                EmptyState("No link selected", "Pick a link on the left to see its details, or create a new one.")
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < compactWidth) {
            when (selectedElement) {
                null -> {
                    list(Modifier.fillMaxSize())
                }

                else -> {
                    Column(Modifier.fillMaxSize()) {
                        TextButton(onClick = { selectedElement = null }, modifier = Modifier.padding(start = 12.dp, top = 8.dp)) {
                            Text("‹ All links")
                        }
                        details()
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.width(sidebarWidth).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    details()
                }
            }
        }
    }
}
