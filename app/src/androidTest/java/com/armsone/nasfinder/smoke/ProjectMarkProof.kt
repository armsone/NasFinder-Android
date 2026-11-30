package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.media.MediaMetadataRetriever
import androidx.core.content.FileProvider
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.effect.MultipleInputVideoGraph
import androidx.media3.transformer.CompositionPlayer
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.data.PrivacyMode
import com.armsone.nasfinder.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID

private fun Bitmap.brightCorner(): Int {
    var count = 0
    for (y in (height * 0.7).toInt() until height) for (x in width / 2 until width) {
        val c = getPixel(x, y)
        if ((c ushr 16 and 255) > 185 && (c ushr 8 and 255) > 185 && (c and 255) > 185) count++
    }
    return count
}

/** The real preview composes into an app-owned surface without accessing the device display. */
internal suspend fun previewMark(app: NasFinderApplication, session: TrailerSession, evidence: File, logoWitness: Boolean = false): Int = withContext(Dispatchers.Main) {
    val project = checkNotNull(session.editor)
    val built = TrailerExporter.prepareCompositionForPreview(
        app, session.scenes, session.format, outroCard = project.outroCard,
        personalMark = project.personalMark, logoMark = project.logoMark, projectDirectory = session.directory,
        directVideoInputs = true, previewMaxLongSide = 640,
    )
    val reader = ImageReader.newInstance(640, 360, PixelFormat.RGBA_8888, 3)
    val player = CompositionPlayer.Builder(app).setVideoGraphFactory(MultipleInputVideoGraph.Factory()).build()
    var brightest = 0
    try {
        check(built.mappings.any { it.sceneKey == -998L })
        player.volume = 0f
        player.setVideoSurface(reader.surface, Size(reader.width, reader.height))
        player.setComposition(built.composition)
        player.prepare()
        player.play()
        withTimeout(18_000) {
            while (player.playbackState != Player.STATE_ENDED && player.currentPosition / 1000.0 < built.effectiveTotalDurationSeconds - 0.02) {
                player.playerError?.let { throw it }
                reader.acquireLatestImage()?.use { image ->
                    val plane = image.planes.first()
                    val padded = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    val frame = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
                    val count = if (logoWitness) frame.logoPixels() else frame.brightCorner()
                    if (count > brightest) {
                        brightest = count
                        evidence.outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    if (frame !== padded) frame.recycle()
                    padded.recycle()
                }
                delay(25)
            }
        }
    } finally {
        player.release()
        reader.close()
        built.releaseOwnedTempFiles()
    }
    check(brightest > 20) { "No mark in live preview, brightest=$brightest" }
    brightest
}

internal suspend fun projectMarkProof(inst: Instrumentation): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val fixture = File(app.getExternalFilesDir(null), "nasfinder-244-source.mp4")
    val render = File(fixture.parentFile, "nasfinder-244-render.mp4")
    val preview = File(fixture.parentFile, "nasfinder-244-preview.png")
    check(fixture.isFile && !render.exists() && !preview.exists())
    val dir = File(app.cacheDir, "shares/qa-group-${UUID.randomUUID()}").apply { check(mkdirs()) }
    val file = fixture.copyTo(File(dir, "연습 영화.mp4"))
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", file)
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    val scope = PrivacyMode.isActive
    val store = MovieProjectGroups(app.filesDir, scope)
    var groupId: String? = null
    var projectId: String? = null
    try {
        suspend fun saved() = withTimeout(60_000) { model.state.first { state ->
            check(state.trailer?.error == null) { state.trailer?.error.orEmpty() }
            state.trailer?.prepared == true && state.trailer?.saveState == EditorSaveState.SAVED
        }.trailer!! }
        withContext(Dispatchers.Main) { model.startLocalMediaTrailer(listOf(uri)) }
        val first = saved()
        val id = checkNotNull(first.draftId)
        projectId = id
        check(first.editor!!.personalMark == null)
        val name = "연습 영화 ${UUID.randomUUID()}"
        val group = store.create(name, id)
        groupId = group
        fun members() = MovieProjectGroups(app.filesDir, scope).list().single { it.id == group && it.name == name }.projects
        check(members() == setOf(id))
        check(runCatching { MovieProjectGroups(app.filesDir, !scope).list() }.isFailure)
        store.setMembership(group, id, false)
        check(members().isEmpty() && TrailerDraftStore.draft(id)?.sources?.single()?.file?.isFile == true)
        store.setMembership(group, id, true)
        val mark = SceneCaption("내 영화 · NF", size = CaptionSize.SMALL, column = 4, row = 4)
        withContext(Dispatchers.Main) {
            model.editorSetOutroCard(TrailerTitleCard(enabled = true, title = "END", duration = 1.5, usesFirstOrLastImage = false))
            model.editorSetPersonalMark(mark)
        }
        check(saved().editor!!.personalMark?.text == mark.text)
        withContext(Dispatchers.Main) { model.editorUndo() }
        check(saved().editor!!.personalMark == null)
        withContext(Dispatchers.Main) { model.editorRedo() }
        check(saved().editor!!.personalMark?.text == mark.text)
        withContext(Dispatchers.Main) { model.suspendTrailerDraft() }
        val fromGroup = TrailerDraftStore.getAllDrafts().single { it.id in members() }
        withContext(Dispatchers.Main) { model.resumeTrailerDraft(fromGroup) }
        val reopened = saved()
        check(reopened.draftId == id && reopened.editor!!.personalMark?.let { it.text == mark.text && it.column == 4 && it.row == 4 } == true)
        store.dissolve(group)
        groupId = null
        check(store.list().none { it.id == group } && TrailerDraftStore.draft(id) != null)
        val previewPixels = previewMark(app, reopened, preview)
        withContext(Dispatchers.Main) { model.exportEditorProject(saveToPhoneHard = true) }
        val state = withTimeout(150_000) { model.state.first { s ->
            check(s.trailer?.error == null && s.trailer?.export?.error == null) { s.trailer?.error ?: s.trailer?.export?.error.orEmpty() }
            s.trailer?.saved == true
        } }
        val receipt = File(reopened.directory, "phonehard-save.receipt").readLines()
        val result = state.inboxFiles.single { it.id == UUID.fromString(receipt[1]) }
        withContext(Dispatchers.Main) { model.previewInboxFile(result) }
        withTimeout(15_000) { model.state.first { it.imagePreview?.cachedFile == result.file && it.imagePreview?.kind == BuiltInPreviewKind.VIDEO } }
        result.file.copyTo(render)
        val reader = MediaMetadataRetriever()
        val evidence = try {
            reader.setDataSource(render.path)
            val lengthMs = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            fun countAt(ms: Long): Int {
                val bitmap = checkNotNull(reader.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 640, 360))
                return try { bitmap.brightCorner() } finally { bitmap.recycle() }
            }
            val body = countAt(500)
            val end = countAt(lengthMs - 400)
            check(body > 20 && end < 5) { "Unexpected exported lower right: body=$body ending=$end duration=$lengthMs" }
            "preview=$previewPixels body=$body ending=$end, duration=${lengthMs}ms"
        } finally { reader.release() }
        check(file.readBytes().contentEquals(fixture.readBytes()))
        return "PASS named collection create/add/remove/reopen/dissolve, opposite scope rejected, input and project retained; optional mark undo/redo, reopened position 4,4, visual preview, saved and reopened MP4 ($evidence)"
    } finally {
        groupId?.let { store.dissolve(it) }
        val own = TrailerDraftStore.getAllDrafts().firstOrNull { it.id == projectId || it.sources.singleOrNull()?.originKey == "local:$uri" }
        if (own != null) {
            val receipt = File(own.directory, "phonehard-save.receipt")
            receipt.takeIf(File::isFile)?.readLines()?.getOrNull(1)?.let { check(app.inbox.delete(UUID.fromString(it))) }
            withContext(Dispatchers.Main) {
                model.closeImagePreview()
                if (model.state.value.trailer?.draftId == own.id) model.suspendTrailerDraft()
            }
            check(TrailerDraftStore.removeDraft(own))
        }
        check(dir.deleteRecursively())
    }
}
