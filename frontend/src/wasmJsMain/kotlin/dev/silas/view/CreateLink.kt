package dev.silas.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val shortUrlPattern = Regex("[A-Za-z0-9_-]{0,20}")
private val httpUrlPattern = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

/** Form for a new link. The same rules as on the server are checked while typing. */
@Composable
fun CreateLinkView(
    origin: String,
    onCreate: (fullUrl: String, shortUrl: String) -> Unit,
) {
    var fullUrl by remember { mutableStateOf("") }
    var shortUrl by remember { mutableStateOf("") }
    val fullUrlInvalid = fullUrl.isNotBlank() && !httpUrlPattern.matches(fullUrl.trim())
    val shortUrlInvalid = !shortUrlPattern.matches(shortUrl.trim())

    Column(
        modifier = Modifier.padding(24.dp).widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // on a phone the title bar of the screen already says it
        if (!LocalNarrowLayout.current) Text("New link", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = fullUrl,
            onValueChange = { fullUrl = it },
            label = { Text("Target url") },
            placeholder = { Text("https://example.org/a/very/long/path") },
            supportingText = { Text(if (fullUrlInvalid) "Has to be an http or https url" else "Where the short link leads to") },
            isError = fullUrlInvalid,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = shortUrl,
            onValueChange = { shortUrl = it },
            label = { Text("Short url (optional)") },
            prefix = { Text("$origin/") },
            supportingText = {
                Text(
                    if (shortUrlInvalid) {
                        "Up to 20 characters of a-z, A-Z, 0-9, - and _"
                    } else {
                        "Leave empty for a random one"
                    },
                )
            },
            isError = shortUrlInvalid,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onCreate(fullUrl.trim(), shortUrl.trim()) },
            enabled = fullUrl.isNotBlank() && !fullUrlInvalid && !shortUrlInvalid,
        ) {
            Text("Create")
        }
    }
}
