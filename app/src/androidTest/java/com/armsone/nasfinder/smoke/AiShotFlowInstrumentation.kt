package com.armsone.nasfinder.smoke

import android.app.Activity
import android.app.Instrumentation
import android.media.MediaMetadataRetriever
import android.os.Bundle
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.aishot.*
import com.armsone.nasfinder.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID

/** Uses only the supplied synthetic clip and this run's unique candidates, project and receipt. */
class AiShotFlowInstrumentation : Instrumentation() {
    private var mode: String? = null
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); mode = arguments?.getString("mode"); start() }

    override fun onStart() {
        val result = runCatching {
            runBlocking {
                when (mode) {
                    "legacy-time-prepare", "legacy-time-seed", "legacy-time-hold", "legacy-time-output", "legacy-time-clean" -> oldSceneTimeProof(this@AiShotFlowInstrumentation, checkNotNull(mode))
                    "folder-layout" -> fileJourneyProof(this@AiShotFlowInstrumentation,folderOnly=true)
                    "file-journey" -> fileJourneyProof(this@AiShotFlowInstrumentation)
                    "finished-movies" -> finishedLibraryProof(this@AiShotFlowInstrumentation)
                    "shot-label" -> shotNavigationProof(this@AiShotFlowInstrumentation, labelOnly = true)
                    "shot-navigation" -> shotNavigationProof(this@AiShotFlowInstrumentation)
                    "editor-overview-screen" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation, overview = true, overviewScreenOnly = true)
                    "editor-overview" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation, overview = true)
                    "highlight-pace" -> highlightPaceProof(targetContext.cacheDir)
                    "duration-short" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation, largeOnly = true)
                    "duration-dx" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation, durationDx = true)
                    "travel-export" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation, travelExport = true)
                    "photo-minute" -> singlePhotoMinuteProof(this@AiShotFlowInstrumentation)
                    "exact-time" -> completedMovieProof(this@AiShotFlowInstrumentation,resumeExport=true,exactTime=true)
                    "complete-export" -> completedMovieProof(this@AiShotFlowInstrumentation,resumeExport=true)
                    "complete" -> completedMovieProof(this@AiShotFlowInstrumentation)
                    "projects" -> projectMarkProof(this@AiShotFlowInstrumentation)
                    "chrome-home" -> integratedMovieDesignProof(this@AiShotFlowInstrumentation, chromeHome = true)
                    "homeModes" -> integratedMovieDesignProof(this@AiShotFlowInstrumentation, homeModes = true)
                    "design" -> integratedMovieDesignProof(this@AiShotFlowInstrumentation)
                    "entry" -> integratedMovieDesignProof(this@AiShotFlowInstrumentation, entryOnly = true)
                    "screens" -> integratedMovieDesignProof(this@AiShotFlowInstrumentation, screensOnly = true)
                    "recovery" -> protectedMediaRecoveryProof(this@AiShotFlowInstrumentation)
                    "motion" -> protectedMediaRecoveryProof(this@AiShotFlowInstrumentation, motionOnly = true)
                    else -> verify()
                }
            }
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", result.getOrElse { it.stackTraceToString().take(3500) })
        })
    }

    private suspend fun verify(): String {
        val app = targetContext.applicationContext as NasFinderApplication
        val fixture = File(app.getExternalFilesDir(null), "nasfinder-qa-20261130-aishot-synthetic.mp4")
        val proof = File(fixture.parentFile, "nasfinder-qa-20261130-aishot-result.mp4")
        require(fixture.isFile && !proof.exists())
        val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
        check(model.state.value.trailer == null)
        val metrics = RealtimeImpactMetrics(0.06, 0.30, 0.12)
        val impact = RealtimeImpactClassifier.detectImpact(metrics, 0.008, 0.008, ShotSensitivity.Normal)
        check(impact.isTriggered)
        val evidence = AiShotImpactEvidence(impact.isTriggered, impact.confidence, metrics.peak, metrics.impactScore, metrics.crossingRate, metrics.rms)
        val detector = GolfSwingMotionAnalyzer()
        fun animate(time: Double, amplitude: Double) = detector.observe(GolfSwingVisualSample(time, amplitude, 0.04, 0.2, 0.6, 0.02, 1))
        fun triggers(signal: GolfSwingMotionSignal, time: Double) =
            GolfSwingFusionPolicy.shouldTrigger(evidence, signal, null, time, false, true, false)
        check(!triggers(animate(0.0, 0.05), 0.0))
        listOf(0.3 to 0.05, 0.6 to 0.05, 0.80 to 0.13, 0.95 to 0.15, 1.12 to 0.18).forEach { (time, strength) -> animate(time, strength) }
        val signal = animate(1.30, 0.27)
        check(triggers(signal, 1.30))
        val trigger = checkNotNull(signal.impactTimeSeconds)
        val ownedFiles = mutableListOf<File>()
        var projectId: String? = null
        var inboxId: UUID? = null
        val originKeys = mutableSetOf<String>()
        try {
            suspend fun adopt(current: Boolean) {
                withContext(Dispatchers.Main) { model.openAiShot(current) }
                val target = checkNotNull(model.aiShotTarget.value)
                val candidate = File(target.directory, "aishot-${System.currentTimeMillis()}-1-${UUID.randomUUID()}.mp4")
                ownedFiles += candidate
                AiShotVideoTrimmer.saveCandidate(app, fixture, candidate, trigger, 0.8, 1.0)
                check(candidate in target.files()) {
                    "Test capture visible=${candidate.isFile} bytes=${candidate.length()} directory=${target.directory.isDirectory} " +
                        "sameParent=${candidate.canonicalFile.parentFile == target.directory.canonicalFile} filename=${candidate.name}"
                }
                originKeys += target.origin(candidate)
                withContext(Dispatchers.Main) { model.acceptAiShot(target, listOf(candidate)) }
            }
            adopt(false)
            suspend fun awaitDraft(count: Int) = withTimeout(75_000) {
                model.state.first { state ->
                    val s = state.trailer
                    check(s?.error == null && s?.pendingAdds?.none { it.phase == EditorAddPhase.FAILED } != false) { s?.error ?: "장면 추가 실패" }
                    s != null && s.sources.size == count && s.pendingAdds.isEmpty() && s.saveState == EditorSaveState.SAVED
                }.trailer!!
            }
            val first = awaitDraft(1)
            projectId = checkNotNull(first.draftId)
            val firstScene = first.editor!!.scenes.single()
            check(!firstScene.automationProtected && firstScene.actionEnd == first.sources.single().duration)
            withContext(Dispatchers.Main) { model.editorApplySceneCaption(setOf(firstScene.key), SceneCaption("AiShot QA")) }
            adopt(true)
            val two = awaitDraft(2)
            check(two.draftId == projectId && two.editor!!.scenes.none { it.automationProtected })
            withContext(Dispatchers.Main) { model.editorResetToAutoPlan() }
            val protected = checkNotNull(model.state.value.trailer?.editor).scenes
            check(protected.size == 2 && protected.none { it.automationProtected } && protected.first().caption?.text == "AiShot QA")
            withContext(Dispatchers.Main) { model.exportEditorProject(saveToPhoneHard = true) }
            val saved = withTimeout(150_000) { model.state.first { s ->
                check(s.trailer?.error == null && s.trailer?.export?.error == null) { s.trailer?.error ?: s.trailer?.export?.error.orEmpty() }
                s.trailer?.saved == true
            } }
            val project = checkNotNull(saved.trailer)
            val receipt = File(project.directory, "phonehard-save.receipt").readLines()
            val recordId = UUID.fromString(receipt[1])
            val record = saved.inboxFiles.single { it.id == recordId }
            inboxId = recordId
            withContext(Dispatchers.Main) { model.previewInboxFile(record) }
            val preview = withTimeout(15_000) { model.state.first { it.imagePreview?.cachedFile == record.file }.imagePreview!! }
            check(preview.kind == BuiltInPreviewKind.VIDEO)
            withContext(Dispatchers.Main) {
                val playback = androidx.media3.exoplayer.ExoPlayer.Builder(app).build()
                try {
                    playback.volume = 0f
                    playback.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(preview.cachedFile)))
                    playback.prepare()
                    playback.play()
                    withTimeout(20_000) {
                        while (playback.playbackState != androidx.media3.common.Player.STATE_ENDED) {
                            playback.playerError?.let { throw it }
                            delay(100)
                        }
                    }
                    check(playback.currentPosition >= 500L)
                } finally {
                    playback.release()
                    model.closeImagePreview()
                }
            }
            record.file.copyTo(proof)
            val reader = MediaMetadataRetriever()
            val duration = try {
                reader.setDataSource(proof.path)
                val frame = checkNotNull(reader.getFrameAtTime(500_000))
                frame.recycle()
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            } finally { reader.release() }
            val reopened = TrailerDraftStore.getAllDrafts().single { it.id == projectId }
            check(reopened.sources.map { it.originKey }.toSet() == originKeys)
            withContext(Dispatchers.Main) { model.suspendTrailerDraft(); model.resumeTrailerDraft(reopened) }
            check(model.state.value.trailer?.editor?.scenes?.count { it.automationProtected } == 0)
            return "PASS sound-only rejected, swing+impact accepted, 2 trimmed candidates adopted into same project, swing clips and caption retained, draft reopened, phone-hard preview played to end and MP4 decoded ($duration ms)"
        } finally {
            val ownedDraft = TrailerDraftStore.getAllDrafts().firstOrNull { it.id == projectId || (it.sources.isNotEmpty() && it.sources.all { src -> src.originKey in originKeys }) }
            if (ownedDraft != null) {
                val receipt = File(ownedDraft.directory, "phonehard-save.receipt")
                val ownResult = inboxId ?: receipt.takeIf(File::isFile)?.readLines()?.getOrNull(1)?.let(UUID::fromString)
                if (ownResult != null) check(app.inbox.delete(ownResult))
                withContext(Dispatchers.Main) { if (model.state.value.trailer?.draftId == ownedDraft.id) model.suspendTrailerDraft() }
                check(TrailerDraftStore.removeDraft(ownedDraft))
            }
            ownedFiles.forEach { if (it.exists()) check(it.delete()) }
        }
    }
}
