package com.zeronmodz.githubtools.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.FileContent
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Images / PDFs over this size are not decoded in-app — download instead. */
const val MEDIA_DOWNLOAD_LIMIT_BYTES = 20L * 1024L * 1024L

private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
private val videoExtensions = setOf("mp4", "webm", "mov", "mkv", "3gp")
private val audioExtensions = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac")

fun isImageFile(path: String) =
    path.substringAfterLast('.', "").lowercase() in imageExtensions

fun isVideoFile(path: String) =
    path.substringAfterLast('.', "").lowercase() in videoExtensions

fun isAudioFile(path: String) =
    path.substringAfterLast('.', "").lowercase() in audioExtensions

fun isPdfFile(path: String) =
    path.substringAfterLast('.', "").lowercase() == "pdf"

private fun encodedPath(path: String): String =
    path.split("/").joinToString("/") { segment ->
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

// ------------------------------------------------------------------
// Images — downloaded with the token (private repos), decoded locally
// ------------------------------------------------------------------

@Composable
fun ImagePreviewer(viewModel: GitHubViewModel, file: FileContent) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    var bitmap by remember(file.path) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(file.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path) {
        val owner = repo?.ownerLogin ?: return@LaunchedEffect
        val name = repo?.name ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val bytes = viewModel.api.downloadRaw(owner, name, file.path, branch)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                withContext(Dispatchers.Main) { bitmap = bmp }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    loadError = e.message ?: "Could not load image"
                }
            }
        }
    }

    // Pinch to zoom, drag to pan.
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset += panChange
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .transformable(transformState),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        val err = loadError
        when {
            err != null -> Text(err, color = MaterialTheme.colorScheme.error)
            bmp == null -> CircularProgressIndicator()
            else -> Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.path.substringAfterLast('/'),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        }
    }
}

// ------------------------------------------------------------------
// Video + audio — streamed from raw.githubusercontent.com with the
// token (private repos need it), played by Media3 ExoPlayer.
// ------------------------------------------------------------------

@OptIn(UnstableApi::class)
@Composable
fun MediaPreviewer(viewModel: GitHubViewModel, file: FileContent) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    val token = viewModel.tokenStore.token
    val rawUrl = "https://raw.githubusercontent.com/" +
        "${repo?.ownerLogin}/${repo?.name}/$branch/${encodedPath(file.path)}"
    var playerRef by remember { mutableStateOf<ExoPlayer?>(null) }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val dataSourceFactory = DefaultHttpDataSource.Factory().apply {
                setDefaultRequestProperties(
                    mapOf(
                        "Authorization" to "Bearer ${token ?: ""}",
                        "User-Agent" to "GitHub-Tools-Android/1.1"
                    )
                )
            }
            val player = ExoPlayer.Builder(ctx)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    setMediaItem(MediaItem.fromUri(rawUrl))
                    prepare()
                    playWhenReady = false // user taps play; no surprise sound
                }
            playerRef = player
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        onRelease = { playerRef?.release() }
    )
}

// ------------------------------------------------------------------
// PDF — rendered page by page with the framework PdfRenderer.
// ------------------------------------------------------------------

@Composable
fun PdfPreviewer(viewModel: GitHubViewModel, file: FileContent) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    var pages by remember(file.path) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var loadError by remember(file.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.path) {
        val owner = repo?.ownerLogin ?: return@LaunchedEffect
        val name = repo?.name ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val bytes = viewModel.api.downloadRaw(owner, name, file.path, branch)
                val tmp = File(context.cacheDir, "preview-${file.path.hashCode()}.pdf")
                tmp.writeBytes(bytes)
                val descriptor = ParcelFileDescriptor.open(
                    tmp, ParcelFileDescriptor.MODE_READ_ONLY
                )
                val renderer = PdfRenderer(descriptor)
                val rendered = mutableListOf<Bitmap>()
                val count = minOf(renderer.pageCount, 100)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val width = 1080
                        val height = (width * page.height / page.width).coerceIn(1, 2200)
                        val bmp = Bitmap.createBitmap(
                            width, height, Bitmap.Config.ARGB_8888
                        )
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        rendered.add(bmp)
                    }
                }
                renderer.close()
                descriptor.close()
                withContext(Dispatchers.Main) { pages = rendered }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    loadError = e.message ?: "Could not render PDF"
                }
            }
        }
    }

    val err = loadError
    when {
        err != null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) { Text(err, color = MaterialTheme.colorScheme.error) }
        pages.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(12.dp))
                Text("Rendering PDF…", style = MaterialTheme.typography.bodyMedium)
            }
        }
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(pages) { page ->
                Image(
                    bitmap = page.asImageBitmap(),
                    contentDescription = "PDF page",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}
