package io.github.jadenyuki4.orbitmusic

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.jadenyuki4.orbitmusic.domain.ShinkiAppInfo
import kotlinx.coroutines.launch

internal data class ShinkiRelease(val tag: String, val notes: String, val downloads: List<String>)

internal expect suspend fun latestRelease(): Result<ShinkiRelease?>
internal expect fun platformDiagnostic(): String
internal const val RELEASES = "https://github.com/JadenYuki4/Shinki-music/releases"

internal fun versionParts(tag: String): List<Int> {
    val parts = tag.removePrefix("v").split(".")
    require(parts.size == 3 && parts.all { it.isNotEmpty() && it.all(Char::isDigit) })
    return parts.map(String::toInt)
}

internal fun newerRelease(tag: String, installed: String): Boolean {
    val available = versionParts(tag)
    val local = versionParts(installed)
    val first = local.indices.firstOrNull { available[it] != local[it] } ?: return false
    return available[first] > local[first]
}

@Composable
internal fun MaintenancePanel(onUpdateAvailable: (ShinkiRelease) -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Text("Versión y diagnóstico", style = MaterialTheme.typography.titleLarge)
    FlowRow {
        Button(enabled = !busy, onClick = {
            busy = true
            status = "Consultando GitHub…"
            scope.launch {
                try {
                    latestRelease().fold(
                        onSuccess = { release ->
                            status = when {
                                release == null -> "Todavía no hay una versión pública disponible."
                                newerRelease(release.tag, ShinkiAppInfo.VERSION) -> {
                                    onUpdateAvailable(release)
                                    "Actualización disponible · ${release.tag}"
                                }
                                else -> "Tenés la versión actual."
                            }
                        },
                        onFailure = { status = "No se pudo consultar GitHub. Volvé a intentarlo." },
                    )
                } finally {
                    busy = false
                }
            }
        }) { Text("Buscar actualizaciones") }
        TextButton(onClick = {
            val info = "${ShinkiAppInfo.APP_NAME} de ${ShinkiAppInfo.AUTHOR} · ${ShinkiAppInfo.EDITION} ${ShinkiAppInfo.VERSION} (${ShinkiAppInfo.BUILD_NUMBER})\n" + platformDiagnostic()
            runCatching { clipboard.setText(AnnotatedString(info)) }
                .onSuccess { status = "Diagnóstico copiado." }.onFailure { status = "Portapapeles no disponible." }
        }) { Text("Copiar diagnóstico") }
    }
    if (status.isNotEmpty()) Text(status)
}

@Composable
internal fun ReleaseDialog(release: ShinkiRelease, onDismiss: () -> Unit) {
    val browser = LocalUriHandler.current
    var launchFailed by remember(release) { mutableStateOf(false) }
    fun open(url: String) {
        launchFailed = runCatching { browser.openUri(url) }.isFailure
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aurora ${release.tag.removePrefix("v")} disponible") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(release.notes.ifBlank { "Consultá los cambios de esta versión en GitHub." })
                if (launchFailed) Text("No se pudo abrir el navegador.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            FlowRow {
                release.downloads.forEach { download ->
                    val format = download.substringAfterLast('.').uppercase()
                    TextButton(onClick = { open(download) }) { Text("Descargar $format") }
                }
                TextButton(onClick = { open("$RELEASES/tag/${release.tag}") }) { Text("Ver en GitHub") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
@Composable
internal fun TastePanel(player: Playback?) {
    if (player == null) return
    val rules by player.taste.rules.collectAsState()
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(TasteKind.Artist) }
    val current by player.engine.state.collectAsState()
    Text("Preferencias de recomendaciones", style = MaterialTheme.typography.titleLarge)
    Text("Tus Me gusta de canciones se guardan en Favoritos. Podés cambiar estas reglas en cualquier momento.")
    FlowRow { TasteKind.entries.forEach { value ->
        FilterChip(selected = kind == value, onClick = { kind = value }, label = { Text(value.label) })
    } }
    if (kind == TasteKind.Genre) Text("Se aplica cuando el género figura en el título o la búsqueda que generó la recomendación.")
    OutlinedTextField(name, { if (it.length <= 80) name = it }, singleLine = true, label = { Text(kind.label) }, modifier = Modifier.fillMaxWidth())
    current.track?.subtitle?.takeIf { it.isNotBlank() }?.let { artist ->
        TextButton(onClick = { kind = TasteKind.Artist; name = artist.take(80) }) { Text("Usar artista actual · $artist") }
    }
    FlowRow { TasteMode.entries.filter { kind == TasteKind.Artist || it != TasteMode.Favorite }.forEach { mode ->
        TextButton(enabled = name.isNotBlank(), onClick = { player.taste.set(name, kind, mode); name = "" }) { Text(mode.label) }
    } }
    for (rule in rules) {
        Row(Modifier.fillMaxWidth()) {
            Text("${rule.name} · ${rule.kind.label} · ${rule.mode.label}", Modifier.weight(1f))
            TextButton(onClick = { player.taste.remove(rule) }) { Text("Quitar") }
        }
    }
}
