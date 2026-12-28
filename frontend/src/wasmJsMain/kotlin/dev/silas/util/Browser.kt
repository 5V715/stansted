@file:OptIn(ExperimentalWasmJsInterop::class)

package dev.silas.util

import kotlinx.browser.window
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
