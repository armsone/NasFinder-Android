package com.armsone.nasfinder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.armsone.nasfinder.aishot.AiShotCaptureBuffer
import com.armsone.nasfinder.aishot.AiShotDeparture
import com.armsone.nasfinder.aishot.AiShotDestination
import com.armsone.nasfinder.aishot.AiShotRoute
import java.io.File
import java.util.UUID

internal data class AiShotTarget(
    val filesRoot: File,
    val projectId: String?,
    val projectDirectory: File?,
    val privateMode: Boolean,
    val privateProject: Boolean,
    val startInCapture: Boolean = false,
) {
    private val scope = if (privateMode || privateProject) "private" else "public"
    private val group = projectId?.let { UUID.nameUUIDFromBytes(it.toByteArray()).toString() } ?: "new"
    val directory = File(filesRoot, "aishot_candidates/$scope/$group")

    fun owns(file: File) = file.parentFile == directory && file.canonicalFile == File(directory.canonicalFile, file.name) &&
        candidateName.matches(file.name) && file.isFile && file.length() > 0L
    fun files(): List<File> {
        val entries = directory.listFiles().orEmpty()
        val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
        entries.filter { file ->
            file.name.startsWith(".") && file.name.endsWith(".part.mp4") &&
                candidateName.matches(file.name.removePrefix(".").removeSuffix(".part.mp4")) &&
                file.isFile && file.lastModified() < cutoff
        }.forEach(File::delete)
        return entries.filter(::owns).sortedBy { it.name }
    }
    fun origin(file: File) = "aishot:$scope:$group:${file.name}"

    private companion object {
        val candidateName = Regex("aishot-[0-9]+-[0-9]+-[0-9a-f-]{36}\\.mp4")
    }
}

internal val TrailerSource.isAiShot get() = originKey?.startsWith("aishot:") == true
internal fun TrailerSource.swingScene(key: Long) = EditorScene(key, id, start = 0.0, length = duration,
    actionStart = 0.0, actionEnd = duration)

@Composable
internal fun AiShotReview(
    target: AiShotTarget, onDismiss: () -> Unit, onAccept: (List<File>) -> Unit,
    capture: @Composable (AiShotDeparture, (AiShotDestination) -> Unit) -> Unit = { departure, leave ->
        AiShotRoute(target.projectId ?: "new", departure, leave, candidateDirectory = target.directory)
    },
) {
    var shooting by rememberSaveable(target.directory.path, target.startInCapture) { mutableStateOf(target.startInCapture) }
    var hasOpenedCamera by rememberSaveable(target.directory.path, target.startInCapture) { mutableStateOf(target.startInCapture) }
    val departure = remember(target, shooting) { AiShotDeparture() }
    var refresh by remember { mutableIntStateOf(0) }
    val files by produceState(emptyList<File>(), target, shooting, refresh) {
        if (!shooting) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { target.files() }
    }
    val pending by produceState(emptyList<AiShotCaptureBuffer>(), target, shooting, refresh) {
        if (!shooting) value = AiShotCaptureBuffer.pending(target.directory)
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var retrying by remember { mutableStateOf(false) }
    var retryMessage by remember { mutableStateOf<String?>(null) }
    var discardPending by remember { mutableStateOf(false) }
    var excluded by rememberSaveable(target.directory.path) { mutableStateOf(arrayListOf<String>()) }
    var preview by remember(target) { mutableStateOf<File?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val selected = files.filterNot { it.name in excluded }
    Dialog(onDismissRequest = {
        if (shooting) departure.request(AiShotDestination.CANDIDATES) else onDismiss()
    }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize()) {
            if (shooting) {
                capture(departure) { destination ->
                    when (destination) {
                        AiShotDestination.EXIT -> onDismiss()
                        AiShotDestination.CANDIDATES -> shooting = false
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    item {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("AiShot 스윙 촬영", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                                TextButton(onClick = onDismiss) { Icon(Icons.Default.Close, null); Text("나가기") }
                            }
                            Text("스윙의 움직임과 타격음을 감지해 앞뒤 구간을 담습니다. 작품에 넣은 스윙은 다시 자동 편집해도 길이가 유지됩니다.")
                            Button(onClick = { hasOpenedCamera = true; shooting = true }, enabled = !retrying) {
                                Icon(Icons.Default.Videocam, null); Spacer(Modifier.width(8.dp)); Text(if (hasOpenedCamera) "다시 촬영" else "촬영 시작")
                            }
                            HorizontalDivider()
                            Text("촬영 후보 ${files.size}개", style = MaterialTheme.typography.titleMedium)
                            if (files.isEmpty() && pending.isEmpty()) Text("감지한 스윙이 여기에 모입니다.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (pending.isNotEmpty()) item {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                            Text("구간 저장 대기 ${pending.size}개", style = MaterialTheme.typography.titleMedium)
                            Text(retryMessage ?: "촬영한 스윙을 남겨 두었습니다. 저장 공간을 확보한 뒤 다시 시도할 수 있습니다.")
                            Row {
                                TextButton(enabled = !retrying, onClick = {
                                    retrying = true
                                    scope.launch {
                                        try {
                                            pending.forEach { it.finish(context) }
                                            retryMessage = null
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                        catch (_: Exception) { retryMessage = "구간을 저장하지 못했습니다. 촬영 자료는 보관 중입니다." }
                                        finally { retrying = false; refresh++ }
                                    }
                                }) { Text(if (retrying) "저장 중…" else "구간 저장 다시 시도") }
                                TextButton(enabled = !retrying, onClick = { discardPending = true }) { Text("대기 자료 삭제") }
                            }
                        }
                    }
                    itemsIndexed(files, key = { _, file -> file.name }) { index, file ->
                        val checked = file.name !in excluded
                        Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .toggleable(checked, role = Role.Checkbox) {
                                excluded = ArrayList(if (it) excluded - file.name else excluded + file.name)
                            }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(72.dp, 54.dp).clip(RoundedCornerShape(6.dp))) { FileThumb(file, true) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("스윙 ${index + 1}", style = MaterialTheme.typography.titleMedium)
                            }
                            IconButton(onClick = { preview = file }) { Icon(Icons.Default.PlayArrow, "스윙 ${index + 1} 미리보기") }
                            Checkbox(checked, onCheckedChange = null)
                        }
                    }
                    if (files.isNotEmpty()) item {
                        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                            Button(onClick = { onAccept(selected) }, enabled = selected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text("선택한 ${selected.size}개 작품에 추가")
                            }
                            TextButton(onClick = { confirmDiscard = true }, enabled = selected.isNotEmpty()) { Text("선택한 후보 삭제") }
                        }
                    }
                }
                preview?.let { file ->
                    AlertDialog(onDismissRequest = { preview = null }, title = { Text("스윙 미리보기") },
                        text = { OutputPlayer(file, true, Modifier.fillMaxWidth().heightIn(max = 420.dp).aspectRatio(3f / 4f)) },
                        confirmButton = { TextButton(onClick = { preview = null }) { Text("후보로 돌아가기") } })
                }
                if (discardPending) AlertDialog(onDismissRequest = { discardPending = false },
                    title = { Text("구간 저장을 기다리는 촬영 자료 ${pending.size}개를 삭제할까요?") },
                    confirmButton = { TextButton(onClick = {
                        pending.forEach { it.discard() }; discardPending = false; refresh++
                    }) { Text("삭제") } }, dismissButton = { TextButton(onClick = { discardPending = false }) { Text("취소") } })
                if (confirmDiscard) AlertDialog(onDismissRequest = { confirmDiscard = false },
                    title = { Text("촬영 후보 ${selected.size}개를 삭제할까요?") },
                    confirmButton = { TextButton(onClick = {
                        selected.filter(target::owns).forEach(File::delete)
                        confirmDiscard = false; refresh++
                    }) { Text("삭제") } },
                    dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("취소") } })
            }
        }
    }
}
