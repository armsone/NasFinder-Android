package com.armsone.nasfinder.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

private fun secondsNumber(seconds: Double) = String.format(Locale.US, "%.2f", seconds).trimEnd('0').trimEnd('.')
private val timingShape = RoundedCornerShape(12.dp)

@Composable
private fun TimingButton(label: String, value: String, glyph: ImageVector, enabled: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), action: () -> Unit) {
    OutlinedButton(action, modifier.heightIn(min = 50.dp), enabled = enabled,
        shape = timingShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        MaterialIcon(glyph, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Start,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else LocalContentColor.current)
        Text(value, fontWeight = FontWeight.SemiBold)
        MaterialIcon(Icons.Default.ChevronRight, null, Modifier.size(18.dp))
    }
}

@Composable
internal fun DraftTotalButton(session: TrailerSession, openDuration: () -> Unit) {
    TimingButton("영화 전체 길이", formatDraftClock(session.totalDuration), Icons.Default.Schedule,
        !session.busy && session.export?.running != true, action = openDuration)
}

@Composable
internal fun ProjectDefaultButton(session: TrailerSession, model: NasFinderViewModel, modifier: Modifier = Modifier.fillMaxWidth()) {
    var open by rememberSaveable(session.directory.path) { mutableStateOf(false) }
    val value = session.editor?.defaultSceneSeconds?.let { secondsNumber(it) + "초" } ?: "자동"
    TimingButton("장면 기본 길이", value, Icons.Default.VideoLibrary, !session.busy && session.export?.running != true, modifier) { open = true }
    if (open) ClipTimeDialog(session, model, null) { open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DraftTimingControls(session: TrailerSession, selected: Long?, select: (Long) -> Unit, model: NasFinderViewModel,
    openDuration: () -> Unit) {
    val project = session.editor ?: return
    val scenes = project.scenes.filterNot { it.excluded }
    val sources = remember(session.sources) { session.sources.associateBy { it.id } }
    val durations = remember(project) { project.canonicalClipMappings().associate { it.sceneKey to it.outputDuration } }
    val enabled = !session.busy && session.export?.running != true
    var picked by rememberSaveable(session.directory.path) { mutableStateOf<Long?>(null) }
    var editingScene by rememberSaveable(session.directory.path) { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DraftTotalButton(session, openDuration)
        if (scenes.isNotEmpty()) {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                val defaultWidth = (220.dp * scale).coerceAtMost(maxWidth * .78f)
                if (maxWidth >= 310.dp && scale <= 1.25f) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("장면", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        ProjectDefaultButton(session, model, Modifier.width(defaultWidth))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("장면", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        ProjectDefaultButton(session, model)
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(scenes, key = { _, scene -> scene.key }) { index, scene ->
                    val source = sources[scene.sourceId]
                    val active = picked == scene.key && selected == scene.key
                    val length = secondsNumber(durations[scene.key] ?: scene.length) + "초"
                    Surface(onClick = { select(scene.key); picked = scene.key }, enabled = enabled && source != null,
                        shape = timingShape, color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(if (active) 2.dp else 1.dp,
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.width(98.dp).semantics { this.selected = active; contentDescription = "${index + 1}번 장면 ${source?.name.orEmpty()}, $length, 선택" }) {
                        Column(Modifier.padding(5.dp)) {
                            Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center) {
                                if (source?.thumbnail != null) Image(source.thumbnail.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else MaterialIcon(Icons.Default.Movie, null, Modifier.size(20.dp))
                            }
                            Text(if (scene.freezeFrameAt != null) "정지 · $length" else "${index + 1}  ·  $length", Modifier.padding(3.dp), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            val chosen = picked?.takeIf { it == selected }?.let(project::scene)?.takeUnless { it.excluded }
            if (chosen != null) {
                val displayed = durations[chosen.key] ?: chosen.length
                val revision = session.revision
                val owner = session.movieEditOwner()
                val index = scenes.indexOfFirst { it.key == chosen.key } + 1
                FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("이 장면만", Modifier.semantics { contentDescription = "${index}번 장면만" }, style = MaterialTheme.typography.labelLarge)
                    listOf(-0.5, 0.0, 0.5).forEach { delta ->
                        if (delta == 0.0) {
                            OutlinedButton({ editingScene = chosen.key }, enabled = enabled, shape = timingShape,
                                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "이 장면 길이 직접 입력" }) {
                                Text(secondsNumber(displayed) + "초")
                                MaterialIcon(Icons.Default.ChevronRight, null, Modifier.size(16.dp))
                            }
                        } else {
                            val target = displayed + delta
                            val next = remember(project, chosen.key, target) { session.singleSceneTime(chosen.key, target) }
                            OutlinedIconButton(onClick = { model.applySingleSceneTime(owner, revision, chosen.key, target) },
                                modifier = Modifier.size(48.dp), enabled = enabled && next != null && next != project &&
                                    (next.totalDuration <= MAX_TRAILER_TOTAL_SECONDS || next.totalDuration <= session.totalDuration)) {
                                MaterialIcon(if (delta < 0) Icons.Default.Remove else Icons.Default.Add,
                                    if (delta < 0) "이 장면 0.5초 줄이기" else "이 장면 0.5초 늘리기", Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        } else {
            ProjectDefaultButton(session, model)
        }
    }
    editingScene?.let { key ->
        if (project.scene(key)?.excluded == false) ClipTimeDialog(session, model, key) { editingScene = null }
        else LaunchedEffect(key) { editingScene = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipTimeDialog(session: TrailerSession, model: NasFinderViewModel, key: Long?, close: () -> Unit) {
    val project = session.editor ?: return
    val scene = key?.let(project::scene)
    val source = scene?.let { item -> session.sources.firstOrNull { it.id == item.sourceId } }
    if (key != null && (source == null || scene?.excluded != false)) return
    val owner = remember { session.movieEditOwner() }
    val revision = remember { session.revision }
    val initial = if (scene == null) project.defaultSceneSeconds ?: session.clipLength else scene.length / (scene.adjustments?.rate ?: 1.0)
    var input by rememberSaveable(session.directory.path, key) { mutableStateOf(secondsNumber(initial)) }
    val seconds = input.replace(',', '.').toDoubleOrNull()
    val defaults = remember(session, seconds) { if (key == null && seconds != null) session.clipDefaultChange(seconds) else null }
    val result = remember(session, seconds, key) { if (key != null && seconds != null) session.singleSceneTime(key, seconds) else defaults?.project }
    val tooLong = result != null && result.totalDuration > MAX_TRAILER_TOTAL_SECONDS && result.totalDuration > session.totalDuration
    val title = if (key == null) "장면 기본 길이" else "이 장면만 조절"
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (source == null) "자동 장면과 앞으로 추가할 장면에 적용합니다." else source.name,
                style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(if (key == null) "기본 길이" else "이 장면 길이") }, suffix = { Text("초") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 4, 6).forEach { s -> FilterChip(selected = seconds == s.toDouble(), onClick = { input = s.toString() }, label = { Text("${s}초") }) }
            }
            if (result != null) {
                Text("영화 전체  ${formatDraftClock(session.totalDuration)}  →  ${formatDraftClock(result.totalDuration)}",
                    style = MaterialTheme.typography.titleMedium)
                if (tooLong) Text("영화가 2시간을 넘습니다. 더 짧은 시간을 선택하세요.", color = MaterialTheme.colorScheme.error)
                if (defaults != null) {
                    Text(buildList {
                        add("자동 장면 ${defaults.editable}개")
                        if (defaults.kept > 0) add("개별 편집 ${defaults.kept}개 유지")
                        if (defaults.shorter > 0) add("짧은 원본 ${defaults.shorter}개")
                    }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                } else if (key != null && seconds != null) {
                    val actual = result.canonicalClipMappings().firstOrNull { it.sceneKey == key }?.outputDuration
                    if (actual != null && kotlin.math.abs(actual - seconds) > .034)
                        Text("원본에서 가능한 길이 ${secondsNumber(actual)}초", style = MaterialTheme.typography.bodySmall)
                }
            } else if (input.isNotBlank()) Text("한 프레임 이상, 2시간 이내로 입력하세요.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        Button({
            if (seconds != null) {
                if (key == null) model.applyProjectClipDefault(owner, revision, seconds)
                else model.applySingleSceneTime(owner, revision, key, seconds)
            }
            close()
        }, enabled = result != null && result != project && !tooLong && revision == session.revision) { Text("적용") }
    }, dismissButton = { OutlinedButton(close) { Text("취소") } })
}
