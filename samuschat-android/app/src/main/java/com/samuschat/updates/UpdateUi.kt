package com.samuschat.updates

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner

@Composable
fun UpdateNotice(updater: AppUpdater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    var dismissed by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(owner, updater) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) updater.check() }
        owner.lifecycle.addObserver(observer)
        updater.check()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val release = state.release
    if (release != null && (dismissed != release.versionCode || state.progress != null || state.ready)) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("SamusChat ${release.versionName} disponível", style = MaterialTheme.typography.titleSmall)
                state.progress?.let { value ->
                    LinearProgressIndicator(progress = value / 100f, modifier = Modifier.fillMaxWidth())
                    Text("Baixando: $value%", style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextButton(enabled = state.progress == null, onClick = { if (state.ready) updater.install() else updater.download() }) {
                        Text(if (state.ready) "Instalar" else "Atualizar")
                    }
                    if (!state.ready && state.progress == null) TextButton(onClick = { dismissed = release.versionCode }) { Text("Depois") }
                }
                state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
fun UpdateSettings(updater: AppUpdater) {
    val state by updater.state.collectAsStateWithLifecycle()
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Atualizações", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Verificar automaticamente", modifier = Modifier.weight(1f))
                Switch(checked = state.automatic, onCheckedChange = updater::automatic)
            }
            Text("O Android pedirá sua confirmação para instalar. Sua conta e conversas são mantidas.", style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !state.checking && state.progress == null, onClick = { updater.check(manual = true) }) {
                Text(if (state.checking) "Verificando…" else "Verificar atualizações")
            }
            state.release?.let {
                Text(it.notes, style = MaterialTheme.typography.bodySmall)
                Button(enabled = state.progress == null, onClick = { if (state.ready) updater.install() else updater.download() }) {
                    Text(if (state.ready) "Instalar ${it.versionName}" else "Baixar ${it.versionName}")
                }
            }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
