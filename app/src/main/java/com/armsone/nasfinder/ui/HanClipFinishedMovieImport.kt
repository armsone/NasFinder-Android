package com.armsone.nasfinder.ui

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.data.PrivacyMode
import com.armsone.nasfinder.data.SharedInboxRecord
import com.armsone.nasfinder.data.SharedInboxStore
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun HanClipFinishedMovieImportDialog(model: NasFinderViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext as NasFinderApplication
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var savedID by rememberSaveable { mutableStateOf<String?>(null) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var pickerPrivate by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val privateMode by PrivacyMode.active.collectAsState()
    val visible = pickerPrivate != true || privateMode
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        val privateCopy = pickerPrivate ?: return@rememberLauncherForActivityResult
        importing = true
        savedID = null
        message = null
        scope.launch {
            try {
                val result = HanClipFinishedMovieImport.save(context, uri, privateCopy)
                model.refreshInbox()
                savedID = result.id.toString()
                message = if (result.alreadyPresent) "같은 완성본이 폰하드에 있습니다." else "완성본을 폰하드에 보관했습니다."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                message = "가져오지 못했습니다. ${failure.localizedMessage ?: "저장 공간과 파일 접근을 확인해 주세요."}"
            } finally {
                importing = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!importing) onDismiss() },
        title = { Text("한클립 완성본 가져오기") },
        text = {
            Column {
                Text("한클립에서 파일로 내보낸 MP4를 선택하세요. 폰하드에 사본을 보관합니다.")
                Spacer(Modifier.height(8.dp))
                Text("원래 장면·자막·음악을 따로 고치려면 한클립의 기존 작품을 여세요.", style = MaterialTheme.typography.bodySmall)
                if (importing) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator()
                    Text("완성본을 확인하고 있어요")
                }
                message?.takeIf { visible }?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it)
                }
                if (savedID != null && visible) {
                    TextButton(onClick = {
                        if (pickerPrivate == true && !PrivacyMode.isActive) return@TextButton
                        model.refreshInbox()
                        val item = model.state.value.inboxFiles.firstOrNull { it.id.toString() == savedID }
                        if (item == null) {
                            savedID = null
                            message = "폰하드에서 이 파일을 찾을 수 없습니다."
                        } else {
                            onDismiss()
                            model.previewInboxFile(item)
                        }
                    }) { Text("완성본 재생") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !importing, onClick = {
                savedID = null
                message = null
                pickerPrivate = PrivacyMode.isActive
                picker.launch(arrayOf("video/mp4"))
            }) { Text("MP4 선택") }
        },
        dismissButton = { TextButton(enabled = !importing, onClick = onDismiss) { Text("닫기") } },
    )
}

internal object HanClipFinishedMovieImport {
    data class Result(val id: UUID, val alreadyPresent: Boolean)
    private val writer = Mutex()

    suspend fun save(context: NasFinderApplication, uri: Uri, isPrivate: Boolean): Result = withContext(Dispatchers.IO) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "파일 선택기에서 완성 MP4를 선택해 주세요." }
        val resolver = context.contentResolver
        val (name, sizeHint) = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameColumn >= 0) cursor.getString(nameColumn) else null
                val size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn) else null
                name to size
            } ?: (null to null)
        val basename = name?.takeIf { it.isNotBlank() } ?: "한클립 완성본"
        val displayName = if (basename.endsWith(".mp4", ignoreCase = true)) basename else "$basename.mp4"
        val stage = File.createTempFile("hanclip-import-", ".mp4", context.cacheDir)
        try {
            val bytes = resolver.openInputStream(uri)?.use { input ->
                stage.outputStream().use { input.copyTo(it) }
            } ?: throw IOException("선택한 파일을 열 수 없습니다.")
            require(bytes > 0L && (sizeHint == null || sizeHint < 0L || sizeHint == bytes)) { "파일을 끝까지 읽지 못했습니다." }
            val retriever = MediaMetadataRetriever()
            try {
                try {
                    retriever.setDataSource(stage.absolutePath)
                } catch (failure: RuntimeException) {
                    throw IOException("완성 MP4를 읽을 수 없습니다.", failure)
                }
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                val video = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                val type = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                require(duration != null && duration > 0 && video == "yes" && type == "video/mp4") {
                    "영상 트랙이 있는 완성 MP4를 선택해 주세요."
                }
            } finally {
                retriever.release()
            }
            writer.withLock {
                currentCoroutineContext().ensureActive()
                commit(context.inbox, stage, displayName, isPrivate)
            }
        } finally {
            stage.delete()
        }
    }

    private fun commit(store: SharedInboxStore, stage: File, name: String, isPrivate: Boolean): Result {
        val size = stage.length()
        val records = store.allRecords()
        check(!store.privateMetadataUnreadable) { "폰하드의 공개 범위를 확인할 수 없습니다." }
        val existing = records.firstOrNull { record ->
            record.byteCount == size && PrivacyMode.isPhoneHardPathPrivate(record.storedFilename) == isPrivate &&
                matches(store, record, stage)
        }
        if (existing != null) return Result(existing.id, alreadyPresent = true)
        val saved = stage.inputStream().use { input ->
            store.import(name, "video/mp4", input, isPrivate = isPrivate)
        }
        return Result(saved.id, alreadyPresent = false)
    }

    private fun matches(store: SharedInboxStore, record: SharedInboxRecord, stage: File): Boolean {
        val stored = runCatching { store.file(record) }.getOrNull() ?: return false
        if (stored.length() != stage.length() || Files.isSymbolicLink(stored.toPath())) return false
        // Files.mismatch is not available on all supported Android versions.
        return DataInputStream(stored.inputStream().buffered()).use { left ->
            DataInputStream(stage.inputStream().buffered()).use { right ->
                val a = ByteArray(DEFAULT_BUFFER_SIZE)
                val b = ByteArray(DEFAULT_BUFFER_SIZE)
                var remaining = stage.length()
                while (remaining > 0) {
                    val count = minOf(remaining, a.size.toLong()).toInt()
                    left.readFully(a, 0, count)
                    right.readFully(b, 0, count)
                    if (!a.contentEquals(b)) return false
                    remaining -= count
                }
                left.read() == -1 && right.read() == -1
            }
        }
    }
}
