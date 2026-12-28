@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.silas.util

import kotlinx.browser.window
import org.w3c.dom.events.Event
import kotlin.js.ExperimentalWasmJsInterop

/** `https://host[:port]` the console was loaded from, which is also where the short links live. */
fun pageOrigin(): String = window.location.origin

/** Leaves the console for [url], used for the sign in and sign out pages of the server. */
fun navigateTo(url: String) {
    window.location.href = url
}

private fun jsCopy(text: String): Boolean =
    js("(() => { if (!navigator.clipboard) return false; navigator.clipboard.writeText(text); return true; })()")

/** Puts [text] on the clipboard. `false` if the browser does not allow it (clipboard access needs https or localhost). */
fun copyToClipboard(text: String): Boolean = jsCopy(text)

/** Adds an entry to the browser history without leaving the page, so that "back" has something to return from. */
fun pushHistoryEntry() {
    window.history.pushState(null, "")
}

/** Goes one entry back in the browser history, like the back button or gesture of the browser does. */
fun historyBack() {
    window.history.back()
}

/** Calls [listener] whenever the user went back (or forward) in the browser history. The result removes the listener again. */
fun onHistoryNavigation(listener: () -> Unit): () -> Unit {
    val callback: (Event) -> Unit = { listener() }
    window.addEventListener("popstate", callback)
    return { window.removeEventListener("popstate", callback) }
}
