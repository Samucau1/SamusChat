package com.samuschat.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.samuschat.R
import com.samuschat.util.fetchProtectedAttachment
import java.io.File
import kotlinx.coroutines.*

@Composable
fun AttachmentPreview(url: String, name: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val video = url.substringAfterLast('.').lowercase() in setOf("mp4", "webm", "3gp")
    var file by remember { mutableStateOf<File?>(null) }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var mime by remember { mutableStateOf("application/octet-stream") }
    LaunchedEffect(url, attempt) {
        var local: File? = null
        try {
            val result = fetchProtectedAttachment(context, url)
            local = result.first
            file = result.first
            mime = result.second
            if (video) frame = withContext(Dispatchers.IO) {
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(result.first.path)
                    if (android.os.Build.VERSION.SDK_INT >= 27)
                        reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 240)
                    else reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } catch (_: RuntimeException) { null } finally { reader.release() }
            }
            awaitCancellation()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Não foi possível carregar a mídia." }
        finally { local?.delete() }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val source = file
        if (uri != null && source != null) scope.launch {
            try { withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri)).use { output -> source.inputStream().use { it.copyTo(output) } }
            } } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Não foi possível salvar o arquivo." }
        }
    }
    val download: @Composable () -> Unit = {
        IconButton(onClick = { save.launch(name ?: url.substringAfterLast('/')) },
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = .65f), contentColor = Color.White)) {
            Icon(painterResource(R.drawable.ic_media_save), "Baixar arquivo")
        }
    }
    val source = file
    if (source == null) {
        if (error == null) Text("Carregando mídia…") else TextButton(onClick = { error = null; attempt++ }) { Text("Tentar carregar novamente") }
        return
    }
    Box(Modifier.padding(top = 6.dp).widthIn(max = 280.dp)) {
        Box(Modifier.clickable(onClickLabel = if (video) "Assistir vídeo" else "Ampliar foto") { opened = true }, contentAlignment = Alignment.Center) {
            if (video) {
                Spacer(Modifier.size(240.dp, 140.dp))
                frame?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize()) }
                Surface(color = Color.Black.copy(alpha = .65f), shape = MaterialTheme.shapes.small) { Text(" ▶ ", color = Color.White) }
            } else AsyncImage(source, "Imagem anexada", Modifier.sizeIn(minWidth = 80.dp, minHeight = 64.dp, maxWidth = 280.dp, maxHeight = 220.dp))
        }
        Box(Modifier.align(Alignment.TopEnd)) { download() }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (opened) Dialog(onDismissRequest = { opened = false }) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { opened = false }) { Text("Fechar") }
                    download()
                }
                if (video) {
                    var player by remember { mutableStateOf<VideoView?>(null) }
                    DisposableEffect(source) { onDispose { player?.stopPlayback() } }
                    AndroidView(factory = { viewContext ->
                        VideoView(viewContext).also { view ->
                            player = view
                            view.setMediaController(MediaController(viewContext).apply { setAnchorView(view) })
                            view.setOnErrorListener { _, _, _ -> error = "Este vídeo não pôde ser reproduzido neste aparelho."; opened = false; true }
                            view.setVideoPath(source.absolutePath); view.start()
                        }
                    }, modifier = Modifier.fillMaxWidth().height(260.dp))
                } else AsyncImage(source, "Imagem ampliada", Modifier.fillMaxWidth().heightIn(max = 540.dp))
            }
        }
    }
}
