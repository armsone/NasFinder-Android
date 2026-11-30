package com.armsone.nasfinder.aishot

import android.annotation.SuppressLint
import android.Manifest
import com.armsone.nasfinder.ui.findHostActivity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.OrientationEventListener
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Camera
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SettingsVoice
import androidx.compose.material.icons.outlined.SportsGolf
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.armsone.nasfinder.R
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

internal enum class ShotSensitivity(val title: String) {
    Auto("자동"),
    Quiet("조용함"),
    Normal("일반"),
    Loud("시끄러움")
}

private enum class AiShotCapturePhase(val title: String) {
    Detecting("감지 중"),
    Detected("감지 됨"),
    Saving("저장 중")
}


private enum class ShotLength(
    val title: String,
    val beforeSeconds: Double,
    val afterSeconds: Double
) {
    Short("짧게", 1.5, 1.5),
    Normal("일반", 2.0, 3.0),
    Long("길게", 5.0, 5.0);

    val fullSeconds: Double
        get() = beforeSeconds + afterSeconds

    val timingDescription: String
        get() = "앞 ${durationText(beforeSeconds)}초 · 뒤 ${durationText(afterSeconds)}초"

    val totalDurationDescription: String
        get() = "${durationText(fullSeconds)}초"

    private fun durationText(seconds: Double): String {
        return if (seconds % 1.0 == 0.0) {
            seconds.toInt().toString()
        } else {
            "%.1f".format(seconds)
        }
    }
}

private enum class ZoomPreset(val title: String, val ratio: Double) {
    Half(".5", 0.5),
    One("1", 1.0),
    Two("2", 2.0),
    Four("4", 4.0),
    Eight("8", 8.0)
}

internal fun zoomRatioToControlPosition(ratio: Float, minimum: Float, maximum: Float): Float {
    if (minimum <= 0f || maximum <= minimum) return 0f
    val safeRatio = ratio.coerceIn(minimum, maximum)
    return ((ln(safeRatio) - ln(minimum)) / (ln(maximum) - ln(minimum))).coerceIn(0f, 1f)
}

internal fun zoomControlPositionToRatio(position: Float, minimum: Float, maximum: Float): Float {
    if (minimum <= 0f || maximum <= minimum) return minimum
    val logRatio = ln(minimum) + position.coerceIn(0f, 1f) * (ln(maximum) - ln(minimum))
    return exp(logRatio).coerceIn(minimum, maximum)
}

internal fun zoomRatioAfterHorizontalDrag(
    startRatio: Float,
    dragDistancePx: Float,
    octaveWidthPx: Float,
    minimum: Float,
    maximum: Float
): Float {
    if (octaveWidthPx <= 0f) return startRatio.coerceIn(minimum, maximum)
    val octaveOffset = -dragDistancePx / octaveWidthPx
    return (startRatio * 2f.pow(octaveOffset)).coerceIn(minimum, maximum)
}

private fun zoomRatioTitle(ratio: Float): String {
    if (abs(ratio - 0.5f) < 0.05f) return ".5x"
    val rounded = ratio.toInt()
    return if (abs(ratio - rounded) < 0.05f) "${rounded}x" else "%.1fx".format(ratio)
}

private object AiShotModelInfo {
    val Version = AiShotModelVersion.current.displayName
    const val Title = "몸동작 인식 Ai"
    const val Summary = "골퍼의 스윙 움직임과 관절 흐름을 기기 안에서 보조로 확인하고, 소리 없는 퍼팅도 자세 순서로 감지합니다."
}

private object AiShotPreferenceStore {
    private const val PreferencesName = "hanclip_aishot_preferences"
    private const val SensitivityKey = "sensitivity"
    private const val ShotLengthKey = "shotLength"
    private const val NextShotLengthEdgeKey = "nextShotLengthEdge"

    fun loadSensitivity(context: Context): ShotSensitivity {
        val raw = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .getString(SensitivityKey, ShotSensitivity.Auto.name)
        return runCatching { enumValueOf<ShotSensitivity>(raw.orEmpty()) }
            .getOrDefault(ShotSensitivity.Auto)
    }

    fun saveSensitivity(context: Context, sensitivity: ShotSensitivity) {
        context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString(SensitivityKey, sensitivity.name)
            .apply()
    }

    fun loadShotLength(context: Context, projectId: String): ShotLength {
        val raw = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .getString("$ShotLengthKey.$projectId", ShotLength.Normal.name)
        return runCatching { enumValueOf<ShotLength>(raw.orEmpty()) }
            .getOrDefault(ShotLength.Normal)
    }

    fun saveShotLength(context: Context, projectId: String, shotLength: ShotLength) {
        context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString("$ShotLengthKey.$projectId", shotLength.name)
            .apply()
    }

    fun loadNextShotLengthEdge(context: Context, projectId: String): ShotLength {
        val raw = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .getString("$NextShotLengthEdgeKey.$projectId", ShotLength.Long.name)
        return runCatching { enumValueOf<ShotLength>(raw.orEmpty()) }
            .getOrDefault(ShotLength.Long)
            .takeIf { it != ShotLength.Normal }
            ?: ShotLength.Long
    }

    fun saveNextShotLengthEdge(context: Context, projectId: String, shotLength: ShotLength) {
        val safeValue = if (shotLength == ShotLength.Short) ShotLength.Short else ShotLength.Long
        context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit()
            .putString("$NextShotLengthEdgeKey.$projectId", safeValue.name)
            .apply()
    }
}

@Composable
internal fun AiShotRoute(
    projectId: String,
    departure: AiShotDeparture,
    onLeave: (AiShotDestination) -> Unit,
    candidateDirectory: File
) {
    val context = LocalContext.current
    val accentForeground = Color.White
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val cameraExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val visualAnalyzer = remember { RealtimeVisualAnalyzer() }
    val poseDetector = remember { RealtimePoseDetector() }

    var hasPermissions by remember {
        mutableStateOf(context.hasAiShotPermissions())
    }
    val capturePermissions = remember { arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) }
    val permissionHistory = remember(context) { context.getSharedPreferences("aishot_permission_requests", Context.MODE_PRIVATE) }
    fun settingsRequired(): Boolean {
        val activity = context.findHostActivity() ?: return false
        return capturePermissions.any { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED &&
                permissionHistory.getBoolean(permission, false) && !activity.shouldShowRequestPermissionRationale(permission)
        }
    }
    var openSettings by remember { mutableStateOf(settingsRequired()) }
    var statusText by remember { mutableStateOf(if (hasPermissions) "준비 중" else "권한 필요") }
    var isLifecycleResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        permissionHistory.edit().apply { grants.keys.forEach { putBoolean(it, true) } }.apply()
        openSettings = settingsRequired()
        hasPermissions = grants[Manifest.permission.CAMERA] == true &&
            grants[Manifest.permission.RECORD_AUDIO] == true
        statusText = if (hasPermissions) "준비 중" else "권한 필요"
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasPermissions = context.hasAiShotPermissions()
                    openSettings = settingsRequired()
                    isLifecycleResumed = true
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> isLifecycleResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var cameraPreview by remember { mutableStateOf<Preview?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recordingStartedAtMillis by remember { mutableLongStateOf(0L) }
    var recordingDurationNanos by remember { mutableLongStateOf(0L) }
    var recordingDurationObservedAtMillis by remember { mutableLongStateOf(0L) }
    var hasCleanedAbandonedSessionFiles by remember { mutableStateOf(false) }
    var isRollingRecordingActive by remember { mutableStateOf(false) }
    var triggerTimeSeconds by remember { mutableStateOf<Double?>(null) }
    var activeCaptureSequence by remember { mutableStateOf<Long?>(null) }
    var nextCaptureSequence by remember { mutableLongStateOf(0L) }
    var activeShotLength by remember { mutableStateOf<ShotLength?>(null) }
    var captureProgressTiming by remember { mutableStateOf<ShotLength?>(null) }
    var discardCurrentRecording by remember { mutableStateOf(false) }
    var pendingSaveCount by remember { mutableIntStateOf(0) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var pendingLensFacing by remember { mutableStateOf<Int?>(null) }
    var sensitivity by remember { mutableStateOf(AiShotPreferenceStore.loadSensitivity(context)) }
    var shotLength by remember(projectId) {
        mutableStateOf(AiShotPreferenceStore.loadShotLength(context, projectId))
    }
    var nextShotLengthEdge by remember(projectId) {
        mutableStateOf(AiShotPreferenceStore.loadNextShotLengthEdge(context, projectId))
    }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minimumZoomRatio by remember { mutableFloatStateOf(1f) }
    var maximumZoomRatio by remember { mutableFloatStateOf(8f) }
    var level by remember { mutableDoubleStateOf(0.0) }
    var savedCount by remember { mutableIntStateOf(0) }
    var recordingRemainingMillis by remember { mutableLongStateOf(0L) }
    var shotLengthNotice by remember { mutableStateOf<ShotLength?>(null) }
    var capturePhase by remember { mutableStateOf(AiShotCapturePhase.Detecting) }
    var hasShownIntroSwing by remember { mutableStateOf(false) }
    var isShowingIntroSwing by remember { mutableStateOf(false) }

    @SuppressLint("MissingPermission")
    fun triggerClip(triggerOffsetSeconds: Double = 0.0) {
        val activeRecording = recording ?: return
        if (!isRollingRecordingActive || triggerTimeSeconds != null || departure.requested != null) return
        val now = SystemClock.elapsedRealtime()
        val statusAgeSeconds = ((now - recordingDurationObservedAtMillis).coerceIn(0L, 250L)) / 1000.0
        val elapsedSeconds = recordingDurationNanos / 1_000_000_000.0 + statusAgeSeconds
        if (elapsedSeconds < shotLength.beforeSeconds) {
            statusText = "준비 중"
            return
        }
        val timing = shotLength
        val sequence = nextCaptureSequence
        nextCaptureSequence += 1L
        // 무음 퍼팅은 스트로크 시각으로 당겨 잡는다: min(현재, max(0, strokeTime)).
        triggerTimeSeconds = (elapsedSeconds - triggerOffsetSeconds.coerceAtLeast(0.0))
            .coerceIn(timing.beforeSeconds, elapsedSeconds)
        activeCaptureSequence = sequence
        activeShotLength = timing
        captureProgressTiming = timing
        statusText = ""
        capturePhase = AiShotCapturePhase.Detected
        recordingRemainingMillis = (timing.afterSeconds * 1_000.0).toLong()
        scope.launch {
            val offsetMillis = (triggerOffsetSeconds.coerceAtLeast(0.0) * 1000).toLong()
            val captureEndMillis = SystemClock.elapsedRealtime() +
                ((timing.afterSeconds * 1000).toLong() - offsetMillis).coerceAtLeast(0L)
            delay(600L)
            if (activeCaptureSequence == sequence && triggerTimeSeconds != null) {
                capturePhase = AiShotCapturePhase.Saving
            }
            val stopAtMillis = captureEndMillis + 350L
            while (recording == activeRecording && SystemClock.elapsedRealtime() < stopAtMillis) {
                delay(100L)
                val remainingMillis = (captureEndMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                recordingRemainingMillis = remainingMillis
            }
            if (recording == activeRecording) activeRecording.stop()
        }
    }

    @SuppressLint("MissingPermission")
    fun startRollingRecording() {
        if (!hasPermissions || recording != null || departure.requested != null) return
        val capture = videoCapture ?: return
        visualAnalyzer.reset()
        val outputDirectory = context.cacheDir.resolve("aishot").apply { mkdirs() }
        if (!hasCleanedAbandonedSessionFiles) {
            AiShotVideoTrimmer.cleanupAbandonedSessionFiles(outputDirectory)
            hasCleanedAbandonedSessionFiles = true
        }
        val take = try { AiShotCaptureBuffer.create(candidateDirectory) } catch (_: Exception) {
            statusText = "촬영 저장 공간을 확인해 주세요"
            return
        }
        val outputFile = take.raw
        val options = FileOutputOptions.Builder(outputFile).build()
        discardCurrentRecording = false
        recordingStartedAtMillis = 0L
        recordingDurationNanos = 0L
        recordingDurationObservedAtMillis = 0L
        isRollingRecordingActive = false
        triggerTimeSeconds = null
        activeShotLength = null
        statusText = "준비 중"
        capturePhase = AiShotCapturePhase.Detecting
        val pending = capture.output
            .prepareRecording(context, options)
            .withAudioEnabled()
        val startedRecording = pending.start(cameraExecutor) { event ->
            recordingDurationNanos = event.recordingStats.recordedDurationNanos
            recordingDurationObservedAtMillis = SystemClock.elapsedRealtime()
            if (event is VideoRecordEvent.Start) {
                recordingStartedAtMillis = recordingDurationObservedAtMillis
                isRollingRecordingActive = true
            }
            if (event is VideoRecordEvent.Finalize) {
                val finalizedTrigger = triggerTimeSeconds
                val finalizedTiming = activeShotLength
                val finalizedSequence = activeCaptureSequence
                val shouldDiscard = discardCurrentRecording
                recording = null
                isRollingRecordingActive = false
                triggerTimeSeconds = null
                activeCaptureSequence = null
                activeShotLength = null
                recordingRemainingMillis = 0L
                pendingLensFacing?.let { targetLensFacing ->
                    pendingLensFacing = null
                    lensFacing = targetLensFacing
                }
                if (finalizedTrigger == null || finalizedTiming == null || finalizedSequence == null || outputFile.length() == 0L) {
                    take.discard()
                    if (event.hasError() && !shouldDiscard) statusText = "저장 불가"
                    return@start
                }
                try {
                    take.protect(finalizedSequence, finalizedTrigger, finalizedTiming.beforeSeconds, finalizedTiming.afterSeconds)
                } catch (_: Exception) {
                    statusText = "스윙 구간을 기록할 저장 공간이 부족합니다"
                    return@start
                }
                pendingSaveCount += 1
                scope.launch {
                    try {
                        take.finish(context)
                        savedCount += 1
                        statusText = ""
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        statusText = "후보 화면에서 구간 저장을 다시 시도하세요"
                    } finally {
                        pendingSaveCount = (pendingSaveCount - 1).coerceAtLeast(0)
                    }
                }
            }
        }
        recording = startedRecording
    }

    fun discardAndStopRollingRecording() {
        discardCurrentRecording = true
        recording?.stop()
    }

    LaunchedEffect(isLifecycleResumed) {
        if (!isLifecycleResumed && recording != null) {
            statusText = "촬영 일시 정지"
            discardAndStopRollingRecording()
        }
    }

    LaunchedEffect(recording, isRollingRecordingActive, shotLength) {
        if (recording == null || !isRollingRecordingActive || triggerTimeSeconds != null) {
            return@LaunchedEffect
        }
        val readyAt = recordingStartedAtMillis + (shotLength.beforeSeconds * 1000).toLong()
        val delayMillis = (readyAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        delay(delayMillis)
        if (recording != null && triggerTimeSeconds == null) {
            statusText = ""
            captureProgressTiming = null
        }
    }

    LaunchedEffect(savedCount) {
        if (savedCount == 0) return@LaunchedEffect
        delay(1700L)
        if (recording != null && triggerTimeSeconds == null) statusText = ""
    }

    fun selectNextShotLength() {
        val next = when (shotLength) {
            ShotLength.Normal -> nextShotLengthEdge
            ShotLength.Short,
            ShotLength.Long -> ShotLength.Normal
        }
        if (shotLength == ShotLength.Normal) {
            nextShotLengthEdge = if (next == ShotLength.Long) ShotLength.Short else ShotLength.Long
        }
        shotLength = next
        shotLengthNotice = next
    }


    LaunchedEffect(sensitivity) {
        AiShotPreferenceStore.saveSensitivity(context, sensitivity)
    }

    LaunchedEffect(shotLength) {
        AiShotPreferenceStore.saveShotLength(context, projectId, shotLength)
    }

    LaunchedEffect(nextShotLengthEdge) {
        AiShotPreferenceStore.saveNextShotLengthEdge(context, projectId, nextShotLengthEdge)
    }

    LaunchedEffect(shotLengthNotice) {
        if (shotLengthNotice == null) return@LaunchedEffect
        delay(1700L)
        shotLengthNotice = null
    }

    LaunchedEffect(isRollingRecordingActive) {
        if (!isRollingRecordingActive || hasShownIntroSwing) return@LaunchedEffect
        hasShownIntroSwing = true
        isShowingIntroSwing = true
        delay((shotLength.fullSeconds * 1_000.0).toLong())
        isShowingIntroSwing = false
    }

    // Finish only the confirmed swing's short post-impact window. New navigation stops all other capture.
    val keepCamera = departure.requested == null || triggerTimeSeconds != null
    LaunchedEffect(keepCamera) {
        if (!keepCamera) discardAndStopRollingRecording()
    }
    LaunchedEffect(previewView, lensFacing, hasPermissions, keepCamera) {
        val view = previewView ?: return@LaunchedEffect
        if (!hasPermissions || !keepCamera) return@LaunchedEffect
        discardAndStopRollingRecording()
        val cameraProvider = try {
            context.awaitCameraProvider()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            statusText = "카메라 사용 불가"
            return@LaunchedEffect
        }
        val rotation = view.display?.rotation ?: Surface.ROTATION_0
        val preview = Preview.Builder().setTargetRotation(rotation).build().also {
            it.setSurfaceProvider(view.surfaceProvider)
        }
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.FHD))
            .build()
        val capture = VideoCapture.withOutput(recorder).also { it.targetRotation = rotation }
        val selector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()
        runCatching {
            visualAnalyzer.reset()
            camera = cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            cameraPreview = preview
            videoCapture = capture
        }.onFailure {
            statusText = "카메라 사용 불가"
        }.onSuccess {
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                cameraProvider.unbind(preview, capture)
                cameraPreview = null
                videoCapture = null
                camera = null
            }
        }
    }

    DisposableEffect(cameraPreview, videoCapture) {
        val preview = cameraPreview
        val capture = videoCapture
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                if (preview?.targetRotation == rotation && capture?.targetRotation == rotation) return
                preview?.targetRotation = rotation
                capture?.targetRotation = rotation
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    LaunchedEffect(videoCapture, recording, hasPermissions, isLifecycleResumed, departure.requested) {
        if (departure.requested == null && hasPermissions && isLifecycleResumed && videoCapture != null && recording == null) {
            delay(350L)
            startRollingRecording()
        }
    }

    LaunchedEffect(camera) {
        val boundCamera = camera ?: return@LaunchedEffect
        val zoomState = boundCamera.cameraInfo.zoomState.value
        minimumZoomRatio = zoomState?.minZoomRatio ?: 1f
        maximumZoomRatio = zoomState?.maxZoomRatio ?: 8f
        zoomRatio = zoomRatio.coerceIn(minimumZoomRatio, maximumZoomRatio)
    }

    LaunchedEffect(camera, zoomRatio) {
        val boundCamera = camera ?: return@LaunchedEffect
        val safeRatio = zoomRatio.coerceIn(minimumZoomRatio, maximumZoomRatio)
        runCatching {
            boundCamera.cameraControl.setZoomRatio(safeRatio)
            visualAnalyzer.reset()
        }
    }

    LaunchedEffect(previewView, camera) {
        val view = previewView ?: return@LaunchedEffect
        if (camera == null) return@LaunchedEffect
        var lastPoseAnalysisMillis = 0L
        while (isActive) {
            delay(100L)
            val textureView = view.getChildAt(0) as? TextureView ?: continue
            val bitmap = textureView.getBitmap(8, 8) ?: continue
            visualAnalyzer.analyze(bitmap)
            bitmap.recycle()
            val now = SystemClock.elapsedRealtime()
            val poseInterval = poseAnalysisIntervalMillis(context)
            if (poseInterval != null && now - lastPoseAnalysisMillis >= poseInterval) {
                lastPoseAnalysisMillis = now
                val poseBitmap = textureView.getBitmap(480, 640) ?: continue
                val poseTimeSeconds = now / 1000.0
                poseDetector.analyze(poseBitmap, poseTimeSeconds) { sample ->
                    visualAnalyzer.observePose(sample, poseTimeSeconds)
                }
            }
        }
    }

    LaunchedEffect(
        hasPermissions,
        sensitivity,
        shotLength,
        recording,
        isRollingRecordingActive,
        triggerTimeSeconds,
        departure.requested
    ) {
        if (departure.requested != null || !hasPermissions || recording == null || !isRollingRecordingActive || triggerTimeSeconds != null) {
            return@LaunchedEffect
        }
        withContext(Dispatchers.Default) {
            monitorImpactAudio(
                sensitivity = sensitivity,
                beforeSeconds = shotLength.beforeSeconds,
                visualAnalyzer = visualAnalyzer,
                onLevel = {
                    withContext(Dispatchers.Main) {
                        level = it
                    }
                },
                onImpact = { offsetSeconds ->
                    withContext(Dispatchers.Main) {
                        triggerClip(offsetSeconds)
                    }
                }
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            discardAndStopRollingRecording()
            poseDetector.close()

        }
    }


    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val previewModifier = if (maxHeight >= maxWidth * (4f / 3f)) {
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
        } else {
            Modifier
                .fillMaxHeight()
                .aspectRatio(3f / 4f)
        }

        if (hasPermissions) {
            AndroidView(
                factory = { viewContext ->
                    PreviewView(viewContext).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        previewView = this
                    }
                },
                modifier = previewModifier.align(Alignment.Center)
            )
        } else {
            Box(
                modifier = previewModifier.align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                PermissionPanel(
                    openSettings = openSettings,
                    onRequest = {
                        permissionLauncher.launch(capturePermissions)
                    },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiShotCaptureNavigation(
                departure, if (hasPermissions) statusText else "권한 필요", recording != null, triggerTimeSeconds != null || pendingSaveCount > 0, onLeave
            )

            if (hasPermissions && isRollingRecordingActive) AiShotBottomPanel(
                level = level,
                sensitivity = sensitivity,
                accentColor = Color(0xFF356F62),
                accentForeground = accentForeground,
                isReadyForTrigger = isRollingRecordingActive &&
                    triggerTimeSeconds == null &&
                    recordingDurationNanos / 1_000_000_000.0 >= shotLength.beforeSeconds,
                onSensitivityChange = { sensitivity = it },
                capturePhase = capturePhase
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (hasPermissions && videoCapture != null) AiShotFloatingControls(
                primaryColor = Color(0xFF195C52),
                accentColor = Color(0xFF356F62),
                shotLength = shotLength,
                onShotLengthTap = ::selectNextShotLength,
                zoomRatio = zoomRatio,
                minimumZoomRatio = minimumZoomRatio,
                maximumZoomRatio = maximumZoomRatio,
                onZoomRatioChange = { zoomRatio = it },
                lensLabel = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "전면" else "후면",
                isRecording = captureProgressTiming != null,
                saveProgress = captureProgressTiming?.let { timing ->
                    val fullMillis = timing.fullSeconds * 1_000.0
                    if (triggerTimeSeconds != null) {
                        val elapsedAfterTriggerMillis =
                            timing.afterSeconds * 1_000.0 - recordingRemainingMillis
                        (elapsedAfterTriggerMillis / fullMillis).toFloat().coerceIn(0f, 1f)
                    } else {
                        val afterWeight = timing.afterSeconds / timing.fullSeconds
                        val preparation = (recordingDurationNanos / 1_000_000_000.0 / timing.beforeSeconds)
                            .coerceIn(0.0, 1.0)
                        (afterWeight + preparation * (1.0 - afterWeight)).toFloat()
                    }
                } ?: 0f,
                isReadyForTrigger = isRollingRecordingActive &&
                    triggerTimeSeconds == null &&
                    recordingDurationNanos / 1_000_000_000.0 >= shotLength.beforeSeconds,
                isShowingIntroSwing = isShowingIntroSwing,
                isSwitchingCamera = pendingLensFacing != null,
                onManualRecord = {
                    triggerClip()
                },
                onSwitchCamera = {
                    val targetLensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                        CameraSelector.LENS_FACING_FRONT
                    } else {
                        CameraSelector.LENS_FACING_BACK
                    }
                    if (triggerTimeSeconds != null) {
                        pendingLensFacing = targetLensFacing
                    } else {
                        statusText = "전환 중"
                        discardAndStopRollingRecording()
                        lensFacing = targetLensFacing
                    }
                }
            )
        }

        shotLengthNotice?.let { notice ->
            ShotLengthNoticePanel(
                shotLength = notice,
                primaryColor = Color(0xFF195C52),
                secondaryColor = Color(0xFF356F62),
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

internal enum class AiShotDestination { EXIT, CANDIDATES }

internal class AiShotDeparture {
    var requested by mutableStateOf<AiShotDestination?>(null)
        private set
    private var delivered = false

    fun request(destination: AiShotDestination) {
        if (requested == null) requested = destination
    }

    fun takeIfReady(recording: Boolean, saving: Boolean): AiShotDestination? {
        val next = requested ?: return null
        if (recording || saving || delivered) return null
        delivered = true
        return next
    }
}

@Composable
internal fun AiShotCaptureNavigation(
    departure: AiShotDeparture, status: String, recording: Boolean, saving: Boolean, onLeave: (AiShotDestination) -> Unit,
) {
    val leave by rememberUpdatedState(onLeave)
    LaunchedEffect(departure, departure.requested, recording, saving) {
        departure.takeIfReady(recording,saving)?.let(leave)
    }
    val enabled = departure.requested == null
    val statusText = if (!enabled && saving) "장면 저장 중" else status
    val accentColor = Color(0xFF356F62)
    val isReady = statusText.isEmpty()
    val statusIcon = when (statusText) {
        "준비 중" -> Icons.Outlined.HourglassEmpty
        "권한 필요" -> Icons.Outlined.GppBad
        "전환 중", "카메라 전환 불가" -> Icons.Outlined.Cameraswitch
        "줌 조절 불가" -> Icons.Outlined.ZoomOut
        "3:4 설정 불가" -> Icons.Outlined.AspectRatio
        "카메라 사용 불가" -> Icons.Outlined.Camera
        "저장 불가" -> Icons.Outlined.Save
        "시작 불가" -> Icons.Outlined.Warning
        else -> Icons.Outlined.SportsGolf
    }
    val exitLabel = "AiShot 나가기"
    val candidateLabel = "후보 보기"
    val statusLabel = if (isReady) "AiShot" else statusText
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val buttonStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val statusStyle = buttonStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val labelWidth = with(density) {
        (measurer.measure(exitLabel, buttonStyle).size.width + measurer.measure(candidateLabel, buttonStyle).size.width +
            measurer.measure(statusLabel, statusStyle).size.width).toDp()
    }
    @Composable fun StatusPill() {
        Surface(
            color = if (isReady) accentColor.copy(alpha = 0.24f) else Color(0xFF4F1F24).copy(alpha = 0.78f),
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 5.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isReady) accentColor.copy(alpha = 0.72f) else Color(0xFFE05257).copy(alpha = 0.58f))
        ) {
            Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isReady) Image(painterResource(R.drawable.aishot_icon), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(accentColor))
                else Icon(statusIcon, null, Modifier.size(16.dp), tint = Color.White)
                Text(statusLabel, color = Color.White, style = statusStyle)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Reserve both text widths and the padding/icons before putting the status between the actions.
        val inline = maxWidth >= labelWidth + 176.dp
        val buttonBounds = if (inline) Modifier else Modifier.widthIn(max = (maxWidth - 4.dp) / 2)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AiShotNavigationButton(exitLabel, Icons.Outlined.Close, enabled, buttonBounds) { departure.request(AiShotDestination.EXIT) }
                if (inline) StatusPill()
                AiShotNavigationButton(candidateLabel, Icons.Outlined.VideoLibrary, enabled, buttonBounds) { departure.request(AiShotDestination.CANDIDATES) }
            }
            if (!inline) StatusPill()
        }
    }
}

@Composable
private fun AiShotNavigationButton(
    label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 48.dp),
        color = Color.Black.copy(alpha = 0.52f),
        shape = RoundedCornerShape(999.dp),
        shadowElevation = 5.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
        enabled = enabled,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
            Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AiShotBottomPanel(
    level: Double,
    sensitivity: ShotSensitivity,
    accentColor: Color,
    accentForeground: Color,
    isReadyForTrigger: Boolean,
    onSensitivityChange: (ShotSensitivity) -> Unit,
    capturePhase: AiShotCapturePhase
) {
    val statusColor = when (capturePhase) {
        AiShotCapturePhase.Detecting -> if (isReadyForTrigger) Color(0xFF4FD18A) else Color(0xFFF2B33D)
        AiShotCapturePhase.Detected -> Color(0xFF4FD18A)
        AiShotCapturePhase.Saving -> Color(0xFFE05257)
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Black.copy(alpha = 0.66f),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(statusColor, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(level.coerceIn(0.02, 1.0).toFloat())
                            .height(6.dp)
                            .background(statusColor, RoundedCornerShape(16.dp))
                    )
                }
                Text(
                    capturePhase.title,
                    color = statusColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.width(42.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "감도",
                    color = Color.White.copy(alpha = 0.78f),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(8.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(
                        ShotSensitivity.Loud,
                        ShotSensitivity.Normal,
                        ShotSensitivity.Quiet,
                        ShotSensitivity.Auto
                    ).forEach {
                        AiShotSensitivityButton(
                            text = it.title,
                            selected = sensitivity == it,
                            accentColor = accentColor,
                            accentForeground = accentForeground,
                            modifier = Modifier.weight(1f),
                            onClick = { onSensitivityChange(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiShotSensitivityButton(
    text: String,
    selected: Boolean,
    accentColor: Color,
    accentForeground: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp).semantics { this.selected = selected },
        shape = RoundedCornerShape(6.dp),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier.height(48.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().height(32.dp),
                shape = RoundedCornerShape(6.dp),
                color = if (selected) accentColor else Color.Transparent,
                border = if (selected) {
                    androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                } else {
                    null
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text,
                        color = if (selected) accentForeground else Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AiShotModelInfoRow() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Ai ${AiShotModelInfo.Version} · ${AiShotModelInfo.Title}",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                AiShotModelInfo.Summary,
                color = Color.White.copy(alpha = 0.68f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun AiShotFloatingControls(
    modifier: Modifier = Modifier,
    primaryColor: Color,
    accentColor: Color,
    shotLength: ShotLength,
    onShotLengthTap: () -> Unit,
    zoomRatio: Float,
    minimumZoomRatio: Float,
    maximumZoomRatio: Float,
    onZoomRatioChange: (Float) -> Unit,
    lensLabel: String,
    isRecording: Boolean,
    saveProgress: Float,
    isReadyForTrigger: Boolean,
    isShowingIntroSwing: Boolean,
    isSwitchingCamera: Boolean,
    onManualRecord: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    var isPrecisionZoomVisible by remember { mutableStateOf(false) }
    var isPrecisionZoomInteracting by remember { mutableStateOf(false) }
    val latestZoomRatio by rememberUpdatedState(zoomRatio)
    val zoomOctaveWidthPx = with(LocalDensity.current) { 92.dp.toPx() }
    LaunchedEffect(isPrecisionZoomVisible, isPrecisionZoomInteracting, zoomRatio) {
        if (isPrecisionZoomVisible && !isPrecisionZoomInteracting) {
            delay(500)
            isPrecisionZoomVisible = false
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .height(56.dp)
                .offset(y = if (isPrecisionZoomVisible) (-46).dp else 0.dp)
                .padding(vertical = 5.dp)
                .background(Color.Black.copy(alpha = 0.32f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                .pointerInput(minimumZoomRatio, maximumZoomRatio, zoomOctaveWidthPx) {
                    var startZoom = latestZoomRatio
                    var totalDragX = 0f
                    detectDragGestures(
                        onDragStart = {
                            startZoom = latestZoomRatio
                            totalDragX = 0f
                            isPrecisionZoomVisible = true
                            isPrecisionZoomInteracting = true
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            totalDragX += dragAmount.x
                            val nextZoom = zoomRatioAfterHorizontalDrag(
                                startRatio = startZoom,
                                dragDistancePx = totalDragX,
                                octaveWidthPx = zoomOctaveWidthPx,
                                minimum = minimumZoomRatio,
                                maximum = maximumZoomRatio
                            )
                            onZoomRatioChange(nextZoom)
                        },
                        onDragEnd = {
                            isPrecisionZoomInteracting = false
                        },
                        onDragCancel = {
                            isPrecisionZoomInteracting = false
                        }
                    )
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isPrecisionZoomVisible) {
                Text(
                    zoomRatioTitle(zoomRatio),
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = zoomRatioToControlPosition(
                        zoomRatio,
                        minimumZoomRatio,
                        maximumZoomRatio
                    ),
                    onValueChange = { position ->
                        isPrecisionZoomVisible = true
                        isPrecisionZoomInteracting = true
                        onZoomRatioChange(
                            zoomControlPositionToRatio(
                                position,
                                minimumZoomRatio,
                                maximumZoomRatio
                            )
                        )
                    },
                    onValueChangeFinished = {
                        isPrecisionZoomInteracting = false
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = "정밀 확대 조절"
                            stateDescription = zoomRatioTitle(zoomRatio)
                        }
                )
            } else {
                val factors = ZoomPreset.entries
                    .filter { it.ratio.toFloat() in minimumZoomRatio..maximumZoomRatio }
                val activeFactor = factors.lastOrNull {
                    it.ratio.toFloat() <= zoomRatio + 0.02f
                }
                factors.forEach { option ->
                    val selected = option == activeFactor
                    Button(
                        onClick = {
                            onZoomRatioChange(option.ratio.toFloat())
                            isPrecisionZoomVisible = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .semantics { this.selected = selected },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) {
                                Color.White.copy(alpha = 0.16f)
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (selected) accentColor else Color.White
                        ),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Text(
                            if (selected && option != ZoomPreset.Half) "${option.title}x" else option.title,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingSideButton(
                icon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                title = shotLength.title,
                contentDescription = "샷 시간 ${shotLength.title}, ${shotLength.timingDescription}",
                primaryColor = primaryColor,
                accentColor = accentColor,
                onClick = onShotLengthTap
            )
            if (isRecording) {
                AiShotSaveProgress(progress = saveProgress, accentColor = accentColor)
            } else {
                Button(
                    onClick = onManualRecord,
                    modifier = Modifier
                        .size(88.dp)
                        .semantics {
                            contentDescription = "AiShot 수동 촬영"
                        },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Black.copy(alpha = 0.32f),
                        contentColor = Color.White
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .border(
                                    5.dp,
                                    if (isReadyForTrigger) {
                                        accentColor.copy(alpha = 0.62f)
                                    } else {
                                        Color.White.copy(alpha = 0.28f)
                                    },
                                    CircleShape
                                )
                        )
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .background(
                                    Color.Red.copy(alpha = if (isReadyForTrigger) 1f else 0.42f),
                                    CircleShape
                                )
                        )
                        if (isShowingIntroSwing) {
                            GolfSwingSpriteIndicator(
                                isAnimating = true,
                                playbackDurationSeconds = shotLength.fullSeconds,
                                modifier = Modifier.size(54.dp)
                            )
                        }
                    }
                }
            }
            FloatingSideButton(
                icon = { Icon(Icons.Outlined.Cameraswitch, contentDescription = null) },
                title = lensLabel,
                contentDescription = "카메라 전환, 현재 $lensLabel",
                primaryColor = primaryColor,
                accentColor = accentColor,
                enabled = !isSwitchingCamera,
                onClick = onSwitchCamera
            )
        }
    }
}

@Composable
private fun GolfSwingSpriteIndicator(
    isAnimating: Boolean,
    playbackDurationSeconds: Double,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val frames = remember(context) {
        val sheet = BitmapFactory.decodeResource(context.resources, R.drawable.golf_swing_frames)
        val cellWidth = sheet.width / 6
        val cellHeight = sheet.height / 6
        List(36) { index ->
            Bitmap.createBitmap(
                sheet,
                (index % 6) * cellWidth,
                (index / 6) * cellHeight,
                cellWidth,
                cellHeight
            ).asImageBitmap()
        }
    }
    var frameIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(isAnimating, playbackDurationSeconds) {
        frameIndex = 0
        if (!isAnimating) return@LaunchedEffect
        val playbackDurationMillis = (playbackDurationSeconds * 1_000.0).toLong()
        val finishHoldDurationMillis = minOf(300L, (playbackDurationSeconds * 200.0).toLong())
        val motionDurationMillis = (playbackDurationMillis - finishHoldDurationMillis)
            .coerceAtLeast(100L)
        val frameDelayMillis = (motionDurationMillis / 35L).coerceAtLeast(16L)
        for (index in 0 until frames.lastIndex) {
            frameIndex = index
            delay(frameDelayMillis)
        }
        frameIndex = frames.lastIndex
    }
    Image(
        bitmap = frames[frameIndex],
        contentDescription = null,
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black, CircleShape),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun FloatingSideButton(
    icon: @Composable () -> Unit,
    title: String,
    contentDescription: String,
    primaryColor: Color,
    accentColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .width(116.dp)
            .height(52.dp)
            .background(
                Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.78f))
                ),
                RoundedCornerShape(12.dp)
            )
            .border(1.2.dp, accentColor.copy(alpha = 0.70f), RoundedCornerShape(12.dp))
            .semantics { this.contentDescription = contentDescription },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                title,
                modifier = Modifier.offset(x = 8.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp)
                    .size(30.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(accentColor.copy(alpha = 0.72f), primaryColor.copy(alpha = 0.52f))
                        ),
                        RoundedCornerShape(9.dp)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(9.dp))
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }
        }
    }
}

@Composable
private fun AiShotSaveProgress(progress: Float, accentColor: Color) {
    val safeProgress = progress.coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .width(120.dp)
            .height(52.dp)
            .background(Color.Black.copy(alpha = 0.70f), RoundedCornerShape(12.dp))
            .border(1.dp, accentColor.copy(alpha = 0.70f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .semantics {
                contentDescription = "AiShot 클립 저장 중"
                stateDescription = "${(safeProgress * 100).toInt()}%"
            },
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            "저장 중",
            color = Color.White.copy(alpha = 0.86f),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safeProgress.coerceAtLeast(0.01f))
                    .height(4.dp)
                    .background(accentColor, RoundedCornerShape(999.dp))
            )
        }
    }
}

@Composable
private fun ShotLengthNoticePanel(
    shotLength: ShotLength,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(280.dp)
            .height(116.dp)
            .background(
                Brush.linearGradient(
                    listOf(
                        primaryColor.copy(alpha = 0.58f),
                        Color.Black.copy(alpha = 0.92f),
                        secondaryColor.copy(alpha = 0.40f)
                    )
                ),
                RoundedCornerShape(16.dp)
            )
            .border(1.dp, secondaryColor, RoundedCornerShape(16.dp)),
        color = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.background(
                        Brush.linearGradient(listOf(secondaryColor, primaryColor)),
                        RoundedCornerShape(10.dp)
                    ),
                    color = Color.Transparent,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        Icons.Outlined.Timer,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "샷 시간",
                        color = Color.White.copy(alpha = 0.66f),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        shotLength.timingDescription,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    color = secondaryColor.copy(alpha = 0.48f),
                    shape = CircleShape
                ) {
                    Text(
                        shotLength.totalDurationDescription,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                ShotLength.entries.forEach { option ->
                    val selected = option == shotLength
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .then(
                                if (selected) {
                                    Modifier.background(
                                        Brush.linearGradient(listOf(secondaryColor, primaryColor)),
                                        RoundedCornerShape(8.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            ),
                        color = Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            option.title,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.48f),
                            modifier = Modifier.padding(vertical = 7.dp),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipRow(content: @Composable RowScopeHack.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RowScopeHack.content()
    }
}

private object RowScopeHack

@Composable
private fun DarkFilterChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { this.selected = selected },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) Color(0xFF0D7778) else Color.Black.copy(alpha = 0.36f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) Color(0xFF6BA5A7) else Color.White.copy(alpha = 0.24f)
        )
    ) {
        Box(
            modifier = Modifier.height(48.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                color = Color.White,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PermissionPanel(openSettings: Boolean, onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.padding(24.dp),
            color = Color.White,
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Outlined.SettingsVoice, contentDescription = null, tint = Color(0xFF0B7A4E))
                Text("카메라와 마이크 권한이 필요합니다.", fontWeight = FontWeight.Bold)
                Text(
                    "카메라는 스윙 영상을 찍고, 마이크는 타격음을 감지해 스윙 장면을 자동 저장합니다.",
                    color = Color(0xFF4B5A57),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Button(onClick = if (openSettings) onOpenSettings else onRequest) {
                    Text(if (openSettings) "앱 설정 열기" else "권한 허용")
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
private suspend fun monitorImpactAudio(
    sensitivity: ShotSensitivity,
    beforeSeconds: Double,
    visualAnalyzer: RealtimeVisualAnalyzer,
    onLevel: suspend (Double) -> Unit,
    onImpact: suspend (Double) -> Unit
) {
    val sampleRate = 16_000
    val minBuffer = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(sampleRate / 2)
    val buffer = ShortArray(minBuffer / 2)
    val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        minBuffer
    )
    var ambient = 0.04
    var baseline = 0.008
    var recentLevel = 0.008
    var lastTrigger = 0L
    val readyDelayMillis = (beforeSeconds.coerceAtLeast(0.5) * 1000).toLong()
    val readyPromptSuppressionMillis = 1050L
    var startedAt = 0L
    try {
        recorder.startRecording()
        startedAt = System.currentTimeMillis()
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val count = recorder.read(buffer, 0, buffer.size)
            if (count <= 0) continue
            var sum = 0.0
            var peak = 0.0
            var crossings = 0
            var previousSign = 0
            for (index in 0 until count) {
                val sample = buffer[index] / 32768.0
                val sign = if (sample >= 0.0) 1 else -1
                sum += sample * sample
                peak = max(peak, kotlin.math.abs(sample))
                if (index > 0 && sign != previousSign) {
                    crossings += 1
                }
                previousSign = sign
            }
            val rms = sqrt(sum / count).coerceIn(0.0, 1.0)
            val metrics = RealtimeImpactMetrics(
                rms = rms,
                peak = peak.coerceIn(0.0, 1.0),
                crossingRate = crossings.toDouble() / max(1, count).toDouble()
            )
            val score = metrics.impactScore
            val previousRecentLevel = recentLevel
            val baselineSample = min(score, max(0.004, baseline * 1.35))
            val elapsedMillis = System.currentTimeMillis() - startedAt
            val baselineWeight = if (elapsedMillis < readyDelayMillis) 0.04 else 0.012
            baseline = baseline * (1.0 - baselineWeight) +
                max(0.002, baselineSample) * baselineWeight
            recentLevel = recentLevel * 0.72 + max(0.002, score) * 0.28
            ambient = ambient * 0.94 + rms * 0.06
            onLevel((score * 4.5).coerceIn(0.04, 1.0))
            val now = System.currentTimeMillis()
            val decision = RealtimeImpactClassifier.detectImpact(
                metrics = metrics,
                baseline = baseline,
                previousRecentLevel = previousRecentLevel,
                sensitivity = sensitivity
            )
            val isInsideReadyPromptWindow = now - startedAt <
                readyDelayMillis + readyPromptSuppressionMillis
            val ready = now - startedAt >= readyDelayMillis
            val evidence = AiShotImpactEvidence(
                isTriggered = decision.isTriggered,
                confidence = decision.confidence,
                peak = metrics.peak,
                impactScore = score,
                crossingRate = metrics.crossingRate,
                rms = metrics.rms
            )
            val canBeWeakVisualBackedImpact =
                AiShotModelVersion.current.supportsVisualBackedWeakImpact &&
                    !isInsideReadyPromptWindow &&
                    evidence.peak >= 0.10 &&
                    evidence.impactScore >= 0.065 &&
                    evidence.crossingRate >= 0.08 &&
                    evidence.peak / max(0.001, evidence.rms) >= 3.5
            val shouldTrigger = ready &&
                (decision.isTriggered || canBeWeakVisualBackedImpact) &&
                visualAnalyzer.awaitFusion(
                    evidence = evidence,
                    candidateTimeSeconds = now / 1000.0,
                    isInsideReadyPromptWindow = isInsideReadyPromptWindow
                )
            if (shouldTrigger && now - lastTrigger > 3500L) {
                lastTrigger = now
                onImpact(0.0)
                delay(1500L)
                continue
            }
            // 무음 퍼팅 안전망(Ai 0.6.0): 소리 트리거가 없을 때만 자세 시퀀스로 발동한다.
            val soundlessOffset = visualAnalyzer.pollSoundlessPuttTrigger(
                isReady = ready,
                isInsideReadyPromptWindow = isInsideReadyPromptWindow
            )
            if (soundlessOffset != null && now - lastTrigger > 3500L) {
                lastTrigger = now
                onImpact(soundlessOffset)
                delay(1500L)
            }
        }
    } finally {
        runCatching { recorder.stop() }
        recorder.release()
    }
}

private fun poseAnalysisIntervalMillis(context: Context): Long? {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >=
        PowerManager.THERMAL_STATUS_CRITICAL
    ) {
        return null
    }
    if (powerManager?.isPowerSaveMode == true) return 330L
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        (powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >=
        PowerManager.THERMAL_STATUS_SEVERE
    ) {
        return 400L
    }
    return 200L
}

private data class RealtimeVisualFrame(
    val timeSeconds: Double,
    val cells: DoubleArray,
    val averageBrightness: Double
)

private class RealtimeVisualAnalyzer {
    companion object {
        private const val AnalysisIntervalMillis = 100L
        private const val SignalLifetimeMillis = 750L
        private const val GridWidth = 8
        private const val GridHeight = 8
    }

    @Volatile
    private var latestSignalTimeMillis = 0L

    @Volatile
    private var latestSignalScore = 0.0

    private var lastAnalysisTimeMillis = 0L
    private var lastFrame: RealtimeVisualFrame? = null
    private var visualBaseline = 0.04
    private var processedSignalCount = 0
    private val motionAnalyzer = GolfSwingMotionAnalyzer()
    private val poseAnalyzer = GolfSwingPoseAnalyzer()
    private val puttAnalyzer = GolfPuttStrokeAnalyzer()
    private var latestPoseSignal: GolfSwingPoseSignal? = null
    private var latestPoseObservationConfidence = 0.0
    private var lastValidPoseTimeSeconds = 0.0

    @Synchronized
    fun reset() {
        latestSignalTimeMillis = 0L
        latestSignalScore = 0.0
        lastAnalysisTimeMillis = 0L
        lastFrame = null
        visualBaseline = 0.04
        processedSignalCount = 0
        motionAnalyzer.reset()
        poseAnalyzer.reset()
        puttAnalyzer.reset()
        latestPoseSignal = null
        latestPoseObservationConfidence = 0.0
        lastValidPoseTimeSeconds = 0.0
    }

    fun recentScore(nowMillis: Long = SystemClock.elapsedRealtime()): Double {
        return if (nowMillis - latestSignalTimeMillis <= SignalLifetimeMillis) {
            latestSignalScore
        } else {
            0.0
        }
    }

    @Synchronized
    fun analyze(bitmap: android.graphics.Bitmap) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalysisTimeMillis < AnalysisIntervalMillis) return
        lastAnalysisTimeMillis = now
        val frame = makeFrame(bitmap) ?: return
        val previous = lastFrame
        lastFrame = frame
        if (previous == null || previous.cells.size != frame.cells.size) return

        val differences = DoubleArray(frame.cells.size) { index ->
            abs(frame.cells[index] - previous.cells[index])
        }
        val motion = differences.average()
        val brightnessChange = abs(frame.averageBrightness - previous.averageBrightness)
        val rawVisualEnergy = motion * 2.6 + brightnessChange * 1.4
        visualBaseline = visualBaseline * 0.92 +
            min(rawVisualEnergy, max(0.015, visualBaseline * 1.45)) * 0.08
        val contrast = rawVisualEnergy / max(0.018, visualBaseline)
        latestSignalScore = min(
            1.0,
            max(0.0, contrast - 1.0) * 0.28 +
                min(1.0, motion * 4.0) * 0.48 +
                min(1.0, brightnessChange * 3.0) * 0.24
        )
        latestSignalTimeMillis = now
        motionAnalyzer.observe(golfSwingVisualSample(frame, previous, differences))
        processedSignalCount += 1
        if (processedSignalCount == 1) {
            Log.d("HanClipAiShot", "Visual assist active: 8x8 preview frames")
        }
    }

    @Synchronized
    fun observePose(sample: GolfSwingPoseSample?, timeSeconds: Double) {
        if (sample == null) {
            if (timeSeconds - lastValidPoseTimeSeconds > 0.35) {
                poseAnalyzer.reset()
                puttAnalyzer.reset()
                latestPoseSignal = null
                latestPoseObservationConfidence = 0.0
            }
            return
        }
        lastValidPoseTimeSeconds = timeSeconds
        latestPoseObservationConfidence = sample.confidence
        latestPoseSignal = poseAnalyzer.observe(sample)
        if (AiShotModelVersion.current.supportsSoundlessPuttFallback) {
            puttAnalyzer.observe(sample)
        }
    }

    /**
     * 무음 퍼팅 안전망(HC-AISHOT-008): 확정 스트로크가 융합 조건을 모두 만족하면
     * 현재 시각 대비 스트로크 시각의 오프셋(초)을 반환하고 latch를 소비한다.
     */
    @Synchronized
    fun pollSoundlessPuttTrigger(
        isReady: Boolean,
        isInsideReadyPromptWindow: Boolean
    ): Double? {
        val nowSeconds = SystemClock.elapsedRealtime() / 1000.0
        val stroke = puttAnalyzer.latchedConfirmedStroke(nowSeconds) ?: return null
        val frameAgeSeconds = lastFrame?.let { nowSeconds - it.timeSeconds } ?: Double.MAX_VALUE
        val shouldTrigger = GolfPuttFusionPolicy.shouldTrigger(
            stroke = stroke,
            poseObservationConfidence = latestPoseObservationConfidence,
            secondsSinceLatestPose = nowSeconds - lastValidPoseTimeSeconds,
            secondsSinceLatestVisualFrame = frameAgeSeconds,
            secondsSinceLastGlobalChange = nowSeconds - motionAnalyzer.lastGlobalChangeTimeSeconds,
            isReady = isReady,
            isInsideReadyPromptWindow = isInsideReadyPromptWindow,
            isTriggerPending = false
        )
        if (!shouldTrigger) return null
        puttAnalyzer.consumeConfirmedStroke()
        val strokeTime = stroke.strokeTimeSeconds ?: nowSeconds
        return (nowSeconds - strokeTime.coerceAtLeast(0.0)).coerceAtLeast(0.0)
    }

    suspend fun awaitFusion(
        evidence: AiShotImpactEvidence,
        candidateTimeSeconds: Double,
        isInsideReadyPromptWindow: Boolean
    ): Boolean {
        return withTimeoutOrNull(650L) {
            while (true) {
                if (shouldTrigger(evidence, candidateTimeSeconds, isInsideReadyPromptWindow)) {
                    return@withTimeoutOrNull true
                }
                delay(25L)
            }
            @Suppress("UNREACHABLE_CODE")
            false
        } ?: false
    }

    @Synchronized
    private fun shouldTrigger(
        evidence: AiShotImpactEvidence,
        candidateTimeSeconds: Double,
        isInsideReadyPromptWindow: Boolean
    ): Boolean {
        val nowSeconds = SystemClock.elapsedRealtime() / 1000.0
        val motion = motionAnalyzer.currentSignal(nowSeconds)
        val pose = latestPoseSignal
        val requiresPoseConfirmation = pose != null &&
            nowSeconds - lastValidPoseTimeSeconds <= 0.35 &&
            latestPoseObservationConfidence >= 0.72 &&
            pose.phase != GolfSwingPosePhase.SeekingAddress
        val hasRecentVisualFrame = lastFrame?.let {
            nowSeconds - it.timeSeconds <= 0.35
        } == true
        return GolfSwingFusionPolicy.shouldTrigger(
            evidence = evidence,
            motion = motion,
            pose = pose,
            referenceTimeSeconds = candidateTimeSeconds,
            requiresPoseConfirmation = requiresPoseConfirmation,
            hasRecentVisualFrame = hasRecentVisualFrame,
            isInsideReadyPromptWindow = isInsideReadyPromptWindow
        )
    }

    private fun golfSwingVisualSample(
        frame: RealtimeVisualFrame,
        previous: RealtimeVisualFrame,
        differences: DoubleArray
    ): GolfSwingVisualSample {
        val globalComponent = median(differences)
        val residuals = differences.map { max(0.0, it - globalComponent * 0.65) }
        val activeThreshold = max(0.025, globalComponent * 1.8)
        val widespreadMotion = differences.count { it >= activeThreshold }.toDouble() /
            max(1, differences.size).toDouble()
        val regionStarts = intArrayOf(0, 2, 4)
        var bestRegion = 1
        var bestRegionMotion = 0.0
        regionStarts.forEachIndexed { region, startColumn ->
            val values = mutableListOf<Double>()
            for (row in 1..6) {
                for (column in startColumn until startColumn + 4) {
                    values += residuals[row * 8 + column]
                }
            }
            val localMotion = values.sortedDescending().take(10).average() * 4.0
            if (localMotion > bestRegionMotion) {
                bestRegionMotion = localMotion
                bestRegion = region
            }
        }
        val totalResidual = residuals.sum()
        val strongestResidual = residuals.sortedDescending().take(16).sum()
        val concentration = if (totalResidual > 0.0001) strongestResidual / totalResidual else 0.0
        return GolfSwingVisualSample(
            timeSeconds = frame.timeSeconds,
            localMotion = min(1.0, bestRegionMotion),
            globalMotion = min(1.0, globalComponent * 4.0),
            widespreadMotion = widespreadMotion,
            concentration = min(1.0, concentration),
            brightnessChange = abs(frame.averageBrightness - previous.averageBrightness),
            dominantRegion = bestRegion
        )
    }

    private fun median(values: DoubleArray): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sortedArray()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        } else {
            sorted[middle]
        }
    }

    private fun makeFrame(bitmap: android.graphics.Bitmap): RealtimeVisualFrame? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val cells = DoubleArray(GridWidth * GridHeight)
        var brightnessTotal = 0.0
        var outputIndex = 0
        for (yCell in 0 until GridHeight) {
            val y = ((yCell * bitmap.height + bitmap.height / 2) / GridHeight)
                .coerceIn(0, bitmap.height - 1)
            for (xCell in 0 until GridWidth) {
                val x = ((xCell * bitmap.width + bitmap.width / 2) / GridWidth)
                    .coerceIn(0, bitmap.width - 1)
                val pixel = bitmap.getPixel(x, y)
                val brightness = (
                    android.graphics.Color.red(pixel) * 0.299 +
                        android.graphics.Color.green(pixel) * 0.587 +
                        android.graphics.Color.blue(pixel) * 0.114
                    ) / 255.0
                cells[outputIndex++] = brightness
                brightnessTotal += brightness
            }
        }
        return RealtimeVisualFrame(
            timeSeconds = SystemClock.elapsedRealtime() / 1000.0,
            cells = cells,
            averageBrightness = brightnessTotal / max(1, cells.size).toDouble()
        )
    }
}

internal data class RealtimeImpactMetrics(
    val rms: Double,
    val peak: Double,
    val crossingRate: Double
) {
    val impactScore: Double
        get() {
            val highFrequencyWeight = min(1.0, crossingRate * 10.0)
            return min(1.0, rms * 0.55 + peak * 0.45 + highFrequencyWeight * rms * 0.35)
        }
}

internal data class RealtimeImpactDecision(
    val isTriggered: Boolean,
    val confidence: Double
)

internal object RealtimeImpactClassifier {
    private data class Thresholds(
        val strongScoreFloor: Double,
        val strongBaselineMultiplier: Double,
        val strongPeakFloor: Double,
        val strongPeakBaselineMultiplier: Double,
        val strongRise: Double,
        val strongCrossingRate: Double,
        val strongCrestFactor: Double,
        val distantScoreFloor: Double,
        val distantBaselineMultiplier: Double,
        val distantPeakFloor: Double,
        val distantPeakBaselineMultiplier: Double,
        val distantRise: Double,
        val distantCrossingRate: Double,
        val distantCrestFactor: Double
    )

    fun detectImpact(
        metrics: RealtimeImpactMetrics,
        baseline: Double,
        previousRecentLevel: Double,
        sensitivity: ShotSensitivity
    ): RealtimeImpactDecision {
        val score = metrics.impactScore
        val referenceLevel = max(0.003, max(baseline, previousRecentLevel * 0.82))
        val suddenRise = score / referenceLevel
        val crestFactor = metrics.peak / max(0.001, metrics.rms)
        val thresholds = thresholdsFor(effectiveSensitivity(sensitivity, baseline))
        val strongScoreRequirement = max(
            thresholds.strongScoreFloor,
            baseline * thresholds.strongBaselineMultiplier
        )
        val strongPeakRequirement = max(
            thresholds.strongPeakFloor,
            baseline * thresholds.strongPeakBaselineMultiplier
        )
        val isStrongImpact = score >= strongScoreRequirement &&
            metrics.peak >= strongPeakRequirement &&
            suddenRise >= thresholds.strongRise &&
            metrics.crossingRate >= thresholds.strongCrossingRate &&
            crestFactor >= thresholds.strongCrestFactor

        val distantScoreRequirement = max(
            thresholds.distantScoreFloor,
            baseline * thresholds.distantBaselineMultiplier
        )
        val distantPeakRequirement = max(
            thresholds.distantPeakFloor,
            baseline * thresholds.distantPeakBaselineMultiplier
        )
        val isDistantSharpImpact = score >= distantScoreRequirement &&
            metrics.peak >= distantPeakRequirement &&
            suddenRise >= thresholds.distantRise &&
            metrics.crossingRate >= thresholds.distantCrossingRate &&
            crestFactor >= thresholds.distantCrestFactor

        val isSpeechLikePrompt = metrics.rms >= 0.025 &&
            crestFactor < 3.15 &&
            metrics.crossingRate < 0.16 &&
            suddenRise < 4.8 &&
            score < 0.18

        val confidence = impactConfidence(
            score = score,
            peak = metrics.peak,
            suddenRise = suddenRise,
            crossingRate = metrics.crossingRate,
            crestFactor = crestFactor,
            thresholds = thresholds
        )

        return RealtimeImpactDecision(
            isTriggered = !isSpeechLikePrompt && (isStrongImpact || isDistantSharpImpact),
            confidence = if (isSpeechLikePrompt) 0.0 else confidence
        )
    }

    private fun effectiveSensitivity(
        sensitivity: ShotSensitivity,
        baseline: Double
    ): ShotSensitivity {
        if (sensitivity != ShotSensitivity.Auto) return sensitivity
        return when {
            baseline >= 0.026 -> ShotSensitivity.Loud
            baseline <= 0.009 -> ShotSensitivity.Quiet
            else -> ShotSensitivity.Normal
        }
    }

    private fun thresholdsFor(sensitivity: ShotSensitivity): Thresholds {
        return when (sensitivity) {
            ShotSensitivity.Loud -> Thresholds(
                strongScoreFloor = 0.10,
                strongBaselineMultiplier = 2.7,
                strongPeakFloor = 0.18,
                strongPeakBaselineMultiplier = 4.2,
                strongRise = 2.2,
                strongCrossingRate = 0.07,
                strongCrestFactor = 2.3,
                distantScoreFloor = 0.065,
                distantBaselineMultiplier = 3.4,
                distantPeakFloor = 0.12,
                distantPeakBaselineMultiplier = 5.0,
                distantRise = 3.0,
                distantCrossingRate = 0.10,
                distantCrestFactor = 3.5
            )
            ShotSensitivity.Normal,
            ShotSensitivity.Auto -> Thresholds(
                strongScoreFloor = 0.075,
                strongBaselineMultiplier = 2.3,
                strongPeakFloor = 0.13,
                strongPeakBaselineMultiplier = 3.5,
                strongRise = 1.8,
                strongCrossingRate = 0.05,
                strongCrestFactor = 2.0,
                distantScoreFloor = 0.045,
                distantBaselineMultiplier = 2.8,
                distantPeakFloor = 0.09,
                distantPeakBaselineMultiplier = 4.2,
                distantRise = 2.4,
                distantCrossingRate = 0.08,
                distantCrestFactor = 3.0
            )
            ShotSensitivity.Quiet -> Thresholds(
                strongScoreFloor = 0.055,
                strongBaselineMultiplier = 1.9,
                strongPeakFloor = 0.095,
                strongPeakBaselineMultiplier = 3.0,
                strongRise = 1.55,
                strongCrossingRate = 0.04,
                strongCrestFactor = 1.7,
                distantScoreFloor = 0.035,
                distantBaselineMultiplier = 2.3,
                distantPeakFloor = 0.07,
                distantPeakBaselineMultiplier = 3.4,
                distantRise = 2.0,
                distantCrossingRate = 0.065,
                distantCrestFactor = 2.5
            )
        }
    }

    private fun impactConfidence(
        score: Double,
        peak: Double,
        suddenRise: Double,
        crossingRate: Double,
        crestFactor: Double,
        thresholds: Thresholds
    ): Double {
        val scoreRatio = score / max(0.001, thresholds.distantScoreFloor)
        val peakRatio = peak / max(0.001, thresholds.distantPeakFloor)
        val riseRatio = suddenRise / max(0.001, thresholds.distantRise)
        val crossingRatio = crossingRate / max(0.001, thresholds.distantCrossingRate)
        val crestRatio = crestFactor / max(0.001, thresholds.distantCrestFactor)
        return scoreRatio * 0.28 +
            peakRatio * 0.22 +
            riseRatio * 0.24 +
            min(crossingRatio, 1.8) * 0.13 +
            min(crestRatio, 1.8) * 0.13
    }
}

private fun Context.hasAiShotPermissions(): Boolean {
    return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
}

private suspend fun Context.awaitCameraProvider(): ProcessCameraProvider {
    val future = ProcessCameraProvider.getInstance(this)
    return suspendCancellableCoroutine { continuation ->
        future.addListener(
            {
                if (!continuation.isActive) return@addListener
                runCatching { future.get() }
                    .onSuccess { provider ->
                        if (continuation.isActive) continuation.resume(provider)
                    }
                    .onFailure { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            },
            ContextCompat.getMainExecutor(this)
        )
    }
}
