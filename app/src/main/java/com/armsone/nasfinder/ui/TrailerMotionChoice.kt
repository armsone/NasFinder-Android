package com.armsone.nasfinder.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object TrailerMotionChoice {
    fun originalUri(source: TrailerSource): Uri? {
        val origin = source.originKey?.takeIf { it.startsWith("local:content://") } ?: return null
        return Uri.parse(origin.removePrefix("local:"))
    }

    suspend fun available(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            // The original grant may have expired since the embedded video range was cached.
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { } != null &&
                LocalMotionPhotoReader.inspect(context, uri) != null
        }.getOrDefault(false)
    }

    suspend fun stillExtension(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        when (context.contentResolver.getType(uri)) {
            "image/heic", "image/heic-sequence" -> "heic"
            "image/heif", "image/heif-sequence" -> "heif"
            "image/avif" -> "avif"
            "image/webp" -> "webp"
            "image/png" -> "png"
            else -> "jpg"
        }
    }

    suspend fun copy(context: Context, uri: Uri, toVideo: Boolean, destination: File) = withContext(Dispatchers.IO) {
        val range = LocalMotionPhotoReader.inspect(context, uri) ?: error("모션 사진 원본을 찾을 수 없습니다.")
        val video = if (toVideo) LocalMotionPhotoReader.extractPreview(context, uri, range) { } else null
        try {
            val input = video?.inputStream() ?: context.contentResolver.openInputStream(uri)
                ?: error("원본을 열 수 없습니다.")
            input.use { source ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
        } finally { video?.delete() }
    }
}

@Composable
internal fun TrailerMotionChoiceControl(source: TrailerSource, count: Int, model: NasFinderViewModel) {
    val uri = remember(source.originKey) { TrailerMotionChoice.originalUri(source) } ?: return
    val context = LocalContext.current
    var available by remember(uri) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var work by remember { mutableStateOf<Job?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(uri) { available = TrailerMotionChoice.available(context, uri) }
    if (!available && problem == null) return
    fun change(toVideo: Boolean) {
        menu = false
        if (work != null || source.motionChoice == (if (toVideo) "video" else "still")) return
        problem = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try { model.editorChooseMotionPhoto(source, uri, toVideo) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                problem = failure.localizedMessage ?: "모션 사진 원본을 열 수 없습니다."
                available = TrailerMotionChoice.available(context, uri)
            } finally { work = null }
        }
        work = job
        job.start()
    }
    Column {
        if (available) Row {
            val choice = when (source.motionChoice) { "still" -> "대표 사진"; "video" -> "동영상"; else -> "자동" }
            TextButton(enabled = work == null, onClick = { menu = true }) {
                Text("모션 사진 · $choice" + if (count > 1) " · 같은 재료 ${count}장면" else "")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("대표 사진 사용") }, onClick = { change(false) })
                DropdownMenuItem(text = { Text("동영상 사용") }, onClick = { change(true) })
            }
            if (work != null) TextButton(onClick = { work?.cancel() }) { Text("취소") }
        }
        problem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
