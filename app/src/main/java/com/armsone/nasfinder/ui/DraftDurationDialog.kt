package com.armsone.nasfinder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.armsone.nasfinder.data.PrivacyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToLong

internal fun formatDraftClock(duration: Double): String {
    val hundredths = (duration.coerceAtLeast(0.0) * 100).roundToLong()
    val clock = String.format(Locale.US, "%d:%02d", hundredths / 6000, hundredths / 100 % 60)
    val fraction = hundredths % 100
    return if (fraction == 0L) clock else clock + "." + "%02d".format(Locale.US, fraction).trimEnd('0')
}

@Composable
internal fun DraftDurationDialog(session: TrailerSession, model: NasFinderViewModel, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DraftDurationPane(session, model, onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DraftDurationPane(session: TrailerSession, model: NasFinderViewModel, onDismiss: () -> Unit) {
    val owner = rememberSaveable(session.directory.path) { session.movieEditOwner() }
    val epoch by PrivacyMode.epoch.collectAsState()
    if (!owner.matches(session) || epoch != owner.privacyEpoch) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val initial = formatDraftClock(session.totalDuration).split(':')
    var minutes by rememberSaveable(owner) { mutableStateOf(initial.first()) }
    var seconds by rememberSaveable(owner) { mutableStateOf(initial.last().trimStart('0').let { if (it.startsWith('.')) "0$it" else it.ifEmpty { "0" } }) }
    var song by rememberSaveable(owner) { mutableStateOf(session.musicTrack) }
    var picking by rememberSaveable(owner) { mutableStateOf(false) }
    val base = session.editorSnapshot()
    var originalPreview by remember(minutes, seconds, song, session.revision, base) { mutableStateOf<Boolean?>(null) }
    val min = minutes.ifBlank { "0" }.toIntOrNull()
    val sec = seconds.replace(',', '.').ifBlank { "0" }.toDoubleOrNull()
    val target = if (min != null && min >= 0 && sec != null && sec.isFinite() && sec >= 0)
        (min * 60.0 + sec).takeIf { it > 0 && it <= MAX_TRAILER_TOTAL_SECONDS } else null
    val proposal by produceState<DraftDurationPlan?>(null, owner, session.revision, base, target, song) {
        value = null
        if (target != null) {
            delay(90)
            value = withContext(Dispatchers.Default) { planDraftDuration(session, target, song) }
        }
    }
    val plan = proposal?.takeIf { it.requested == target && it.owner == owner &&
        it.revision == session.revision && it.original == base && (it.result.musicTrack == song || !it.changed) }
    fun setTarget(value: Double) {
        val parts = formatDraftClock(value).split(':')
        minutes = parts.first(); seconds = parts.last()
    }
        Surface(Modifier.fillMaxWidth().widthIn(max = 940.dp).fillMaxHeight().imePadding(),
            color = MaterialTheme.colorScheme.surface) {
            if (picking) {
                UnifiedMusicPickerDialog(model, song, onDismiss = { picking = false }, onSelectTrack = { selected ->
                    if (model.ownsMovieEdit(owner)) {
                        song = selected
                        selected?.let { setTarget(it.durationSeconds) }
                    }
                    picking = false
                })
            } else {
                val focus = LocalFocusManager.current
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val wide = maxWidth >= 720.dp
                    Column(Modifier.widthIn(max = 920.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = if (wide) 24.dp else 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("영화 전체 길이", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            TextButton(onDismiss) { Text("취소") }
                        }
                        @Composable fun Inputs() {
                            Text("목표 시간", style=MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(minutes, { if (it.length <= 4 && it.all(Char::isDigit)) minutes = it },
                                    Modifier.weight(1f), label={Text("분")}, singleLine=true,
                                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number, imeAction=ImeAction.Next))
                                OutlinedTextField(seconds, { if (it.length <= 7 && it.all { c -> c.isDigit() || c == '.' || c == ',' }) seconds = it },
                                    Modifier.weight(1.25f),label={Text("초")},singleLine=true,
                                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal, imeAction=ImeAction.Done),
                                    keyboardActions=KeyboardActions(onDone={focus.clearFocus()}))
                            }
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                listOf(30 to "30초", 60 to "1분", 180 to "3분", 300 to "5분").forEach { (value, label) ->
                                    FilterChip(selected=target == value.toDouble(), onClick={focus.clearFocus(); setTarget(value.toDouble())}, label={Text(label)})
                                }
                                var more by remember { mutableStateOf(false) }
                                Box {
                                    AssistChip({more=true},{Text("다른 길이")})
                                    DropdownMenu(more,{more=false}) {
                                        DropdownMenuItem({Text("추천 길이")}, {
                                            more=false; focus.clearFocus()
                                            setTarget(recommendedTrailerDefaults(session.sources).total + session.cardDuration)
                                        })
                                        DropdownMenuItem({Text("가능한 최소 길이")}, {
                                            more=false; focus.clearFocus()
                                            planDraftDuration(session, 1.0/30, song)?.let { setTarget(it.actual) }
                                        })
                                    }
                                }
                            }
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                OutlinedButton({focus.clearFocus(); originalPreview=null; if (song == null) picking=true else setTarget(song!!.durationSeconds)}) {
                                    Text(if (song == null) "음악 골라 한 곡에 맞추기" else "한 곡 길이 · ${formatDraftClock(song!!.durationSeconds)}")
                                }
                                if (song != null) TextButton({originalPreview=null; picking=true}) { Text("곡 바꾸기") }
                            }
                            song?.let { Text(it.name,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        @Composable fun Result() {
                            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                    Text("현재  ${formatDraftClock(session.totalDuration)}",style=MaterialTheme.typography.bodyLarge)
                                    Text("예상  ${plan?.let { formatDraftClock(it.actual) } ?: "—"}",style=MaterialTheme.typography.headlineSmall,
                                        fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)
                                    if (target == null) Text("0초보다 길고 2시간 이내인 시간을 입력해 주세요.",color=MaterialTheme.colorScheme.error)
                                    if (plan != null) {
                                        val omitted=plan.previousCount - plan.includedCount
                                        val stats=buildList { add("장면 ${plan.includedCount}개"); if (omitted>0) add("이번에 제외 ${omitted}개"); if (omitted<0) add("다시 포함 ${-omitted}개") }
                                        Text(stats.joinToString(" · "),style=MaterialTheme.typography.labelLarge)
                                        plan.reason?.let { Text("목표 ${formatDraftClock(plan.requested)} · $it",style=MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                            if (plan != null) {
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton({focus.clearFocus(); originalPreview=true}) {Text("현재 재생")}
                                    FilledTonalButton({focus.clearFocus(); originalPreview=false},enabled=plan.changed){Text("예상 재생")}
                                }
                                originalPreview?.let { original ->
                                    key(plan,original) {
                                        TrialPlayback(if (original) session else session.applyEditorSnapshot(plan.result),
                                            if (original) "현재 영상" else "예상 영상", onClose={originalPreview=null})
                                    }
                                }
                                Button(onClick={focus.clearFocus(); if(model.applyDraftDuration(plan)) onDismiss()},
                                    modifier=Modifier.fillMaxWidth(),enabled=plan.changed) { Text("이 결과 적용") }
                            }
                        }
                        if (wide) Row(horizontalArrangement=Arrangement.spacedBy(24.dp)) {
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){Inputs()}
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){Result()}
                        } else {
                            Inputs()
                            Result()
                        }
                    }
                }
            }
        }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun TrialPlayback(session: TrailerSession, title: String, onClose: () -> Unit) {
    val project = session.editor ?: return
    val clips = project.scenes.filterNot { it.excluded }
    val state = remember { ClipPlaybackState().apply {
        sceneKey=clips.firstOrNull()?.key; if(project.introCard.enabled) card=TitleSlot.INTRO
        continuous=true; playing=true
    } }
    val host=state.previewHost
    ProjectPreviewEngine(host,session,state,true,{state.sceneKey},{state.sceneKey=it},
        { slot -> if (slot==TitleSlot.INTRO) clips.firstOrNull()?.key else clips.lastOrNull()?.key },null)
    Text(title,style=MaterialTheme.typography.titleSmall)
    Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).background(Color.Black),contentAlignment=Alignment.Center) {
        val player=host.player
        if (player!=null && host.error==null) {
            AndroidView({PlayerView(it).apply{useController=false; resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FIT}},
                update={it.player=player},modifier=Modifier.fillMaxSize())
        } else Text(host.error ?: host.status,color=Color.White)
    }
    fun restart() {
        state.card = if (project.introCard.enabled) TitleSlot.INTRO else null
        state.sceneKey = clips.firstOrNull()?.key
        state.positionMs = 0L
        state.cardPositionMs = 0L
        state.unmappedOutputMs = null
        state.epoch++
        state.continuous = true
        state.playing = true
    }
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton({
            if (state.playing) state.playing = false
            else if (host.player?.playbackState == androidx.media3.common.Player.STATE_ENDED) restart()
            else { state.continuous = true; state.playing = true }
        }) { Text(if (state.playing) "일시 정지" else "재생") }
        TextButton(::restart) { Text("처음부터") }
        TextButton(onClose) { Text("재생 닫기") }
    }
}
