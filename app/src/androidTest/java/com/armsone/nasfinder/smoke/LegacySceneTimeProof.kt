package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** An old-style saved synthetic project. All edits, saving and actual playback after seeding use normal app UI. */
internal suspend fun oldSceneTimeProof(inst: Instrumentation, mode: String): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    val root = File(app.getExternalFilesDir(null), "qa-legacy-100-20261201")
    if (mode == "legacy-time-prepare") {
        check(root.mkdir())
        return "App-owned staging folder created for 100 known fixtures."
    }
    val expected = (1..100).map { "%03d.mp4".format(Locale.ROOT, it) }
    fun verify(files: List<File>) {
        check(files.map { it.name } == expected)
        val sha = MessageDigest.getInstance("SHA-256")
        files.forEach { sha.update(it.readBytes()) }
        check(sha.digest().joinToString("") { "%02x".format(it) } == "b177079112a763eec6d87a1092598ec54c30e772cc51b20673a7ffbb68333123")
    }
    val marker = File(root, "project-id")
    if (mode == "legacy-time-seed") {
        check(!marker.exists())
        val inputs = expected.map { File(root, it) }
        verify(inputs)
        val dir = TrailerDraftStore.newProjectDirectory(app.cacheDir)
        check(dir.listFiles().isNullOrEmpty())
        val sources = inputs.mapIndexed { index, file ->
            TrailerSource(index, file.name, file.copyTo(File(dir, file.name)), 15.0, 384, 216,
                AudioAnalysisResult(emptyList(), 0.0), null, originKey = "aishot:qa-legacy:${index}", isImportant = true)
        }
        val scenes = sources.map { source -> EditorScene(source.id + 1L, source.id, 0.0, 15.0,
            manual = ManualFields.NONE.with(ManualField.TIMING), automationProtected = true,
            actionStart = 0.0, actionEnd = 15.0, caption = if (source.id == 0) SceneCaption("연습") else null) }
        val voices = listOf(295.0, 1498.0).mapIndexed { index, start ->
            TrailerVoiceoverTake(relativeFile = expected.first(), outputStart = start, sourceOut = if (index == 0) 15.0 else 2.0, volume = .1)
        }
        val editor = EditorProject(scenes, autoPlan = false, voiceovers = voices)
        val draft = TrailerDraft(isMusicOverlayMode = false, directory = dir, sources = sources, total = 1500.0,
            clipLength = 15.0, photoClipLength = 2.0, format = TrailerFormat.ORIGINAL, musicTrack = null,
            musicPolicy = TrailerMusicPolicy.LOOP_MUSIC, musicFitCount = 1, output = null,
            customTitle = "번호 영상 100개 · 길이 확인", editor = editor, revision = 1L)
        val oldSession = TrailerSession(directory = dir, sources = sources, editor = editor)
        check(oldSession.totalDuration == 1500.0)
        val short = checkNotNull(planDraftDuration(oldSession, 1.0))
        check(short.includedCount == 30 && abs(short.actual - 1.0) < .034)
        val five = checkNotNull(planDraftDuration(oldSession, 300.0))
        check(five.includedCount == 100 && abs(five.actual - 300.0) < .034)
        val after = checkNotNull(five.result.editor)
        check(after.voiceovers == voices && abs(after.voiceoversForPlayback().single().sourceOut - 5.0) < .001)
        val single = oldSession.copy(sources = sources.take(1), editor = EditorProject(scenes.take(1)))
        val longer = checkNotNull(planDraftDuration(single, 20.0))
        check(abs(longer.actual - 20.0) < .034 && longer.result.editor!!.scenes.last().freezeFrameAt != null)
        check(TrailerDraftStore.saveDraft(draft))
        marker.writeText(draft.id)
        return "100 old protection flags and manual trims; two timed voiceovers; actual 1500s. Proposed 1s/30 scenes, 300s/100 scenes, one 15s source to 20s with final frame."
    }
    val draft = checkNotNull(TrailerDraftStore.draft(marker.readText()))
    verify(draft.sources.map { it.file })
    if (mode == "legacy-time-hold") {
        val dir = File(root, "hold-proof").also { check(it.mkdir()) }
        val source = draft.sources.first()
        val solo = TrailerSession(directory = draft.directory, sources = listOf(source),
            editor = EditorProject(listOf(EditorScene(1L, source.id, 0.0, 15.0, automationProtected = true,
                adjustments = TrailerClipAdjustments(transition = TrailerTransition(.6))))))
        val proposal = checkNotNull(planDraftDuration(solo,20.0))
        val plan = solo.applyEditorSnapshot(proposal.result)
        check(abs(plan.totalDuration - 20.0) < .034 && plan.scenes.last().length > 5.4)
        val movie = File(dir, "20-seconds.mp4")
        try {
            TrailerExporter.export(app, plan.scenes, TrailerFormat.ORIGINAL, movie, projectDirectory = draft.directory) { _, _ -> }
            val reader = android.media.MediaMetadataRetriever()
            try {
                reader.setDataSource(movie.path)
                val seconds = reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toDouble() / 1000
                check(abs(seconds - 20.0) < .08)
                val early = checkNotNull(reader.getFrameAtTime(17_500_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST))
                val late = checkNotNull(reader.getFrameAtTime(19_500_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    var error = 0L
                    var samples = 0
                    for (y in 0 until early.height step 8) for (x in 0 until early.width step 8) {
                        val a = early.getPixel(x,y)
                        val b = late.getPixel(x,y)
                        error += abs(android.graphics.Color.red(a) - android.graphics.Color.red(b))
                        samples++
                    }
                    check(error.toDouble()/samples < 1.5) { "Last frame moved" }
                } finally { early.recycle(); late.recycle() }
            } finally { reader.release() }
            return "15s original with 0.6s dissolve; saved 20s, decoded and compared final still at 17.5s and 19.5s."
        } finally { dir.deleteRecursively() }
    }
    val receipt = File(draft.directory,"phonehard-save.receipt").readLines()
    val record = app.inbox.records().single { it.id == UUID.fromString(receipt[1]) && !it.isPrivate }
    val stored = app.inbox.file(record)
    val copy = File(root,"result-300s.mp4")
    fun hash(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        java.security.DigestInputStream(file.inputStream(),digest).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (input.read(buffer) >= 0) Unit
        }
        return digest.digest()
    }
    check(draft.editor?.scenes?.count { !it.excluded } == 100)
    check(abs(checkNotNull(draft.editor).totalDuration - 300) < .034)
    check(hash(File(draft.directory,receipt[2])).contentEquals(hash(stored)))
    if (mode == "legacy-time-output") {
        if (!copy.exists()) stored.copyTo(copy)
        check(hash(copy).contentEquals(hash(stored)))
    } else {
        check(mode == "legacy-time-clean" && hash(copy).contentEquals(hash(stored)))
        check(TrailerDraftStore.removeDraft(draft))
        check(app.inbox.delete(record.id))
        check(copy.delete() && marker.delete())
    }
    return "Saved record ${record.originalFilename} (${record.byteCount} bytes), 100 clips, 300 seconds, ${mode}."
}
