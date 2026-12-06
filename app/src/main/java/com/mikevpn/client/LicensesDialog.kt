package com.mikevpn.client

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun LicensesDialog(context: Context, onDismiss: () -> Unit) {
    val lines = remember(context) {
        buildList {
            listOf(
                "licenses/NOTICE.txt" to "Mike VPN · attribution",
                "licenses/AndroidLibXrayLite-LICENSE.txt" to "AndroidLibXrayLite · LGPL-3.0",
                "licenses/Xray-core-LICENSE.txt" to "Xray-core · MPL-2.0",
                "licenses/GPL-3.0-LICENSE.txt" to "GNU GPL-3.0 · used by HaGeZi list data",
                "licenses/Apache-2.0-LICENSE.txt" to "Apache License 2.0 · AndroidX, Compose and other dependencies",
            ).forEach { (path, heading) ->
                add("\n===== $heading =====\n")
                val body = runCatching {
                    context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrDefault("License text unavailable in this build.")
                addAll(body.lines())
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Открытые источники") },
        text = {
            Column {
                Text("Сторонние библиотеки и открытые данные; HaGeZi загружается при подключении и не входит в APK.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(modifier = Modifier.heightIn(max = 500.dp)) {
                    items(lines) { line -> Text(line, fontSize = 10.sp) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
