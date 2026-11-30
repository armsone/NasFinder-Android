package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.aishot.AiShotCaptureBuffer
import com.armsone.nasfinder.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

internal suspend fun protectedMediaRecoveryProof(inst: Instrumentation, motionOnly: Boolean = false): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val source = File(app.getExternalFilesDir(null), "nasfinder-qa-20261130-aishot-synthetic.mp4")
    val root = File(app.cacheDir, "shares/qa-motion-${UUID.randomUUID()}").apply { check(mkdirs()) }
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    val motionPhoto = File(root, "연습 스윙.jpg")
    val uri = FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", motionPhoto)
    var draftId: String? = null
    try {
        if (!motionOnly) {
            val target = AiShotTarget(root, null, null, false, false)
            val take = AiShotCaptureBuffer.create(target.directory)
            source.copyTo(take.raw)
            take.protect(1L, 1.3, 0.8, 1.0)
            val dirName = take.raw.parentFile!!.name
            val blocked = File(target.directory, "aishot-${dirName.substringBefore('-')}-1-${dirName.substringAfter('-')}.mp4")
            check(blocked.mkdir())
            check(runCatching { take.finish(app) }.isFailure)
            check(take.raw.length() == source.length() && target.files().isEmpty())
            check(blocked.delete())
            val retry = AiShotCaptureBuffer.pending(target.directory).single()
            val restored = retry.finish(app)
            check(target.files().single() == restored && !take.raw.exists() && AiShotCaptureBuffer.pending(target.directory).isEmpty())
        }
        val still = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        still.eraseColor(android.graphics.Color.rgb(80, 150, 120))
        val jpeg = ByteArrayOutputStream().also { still.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
        still.recycle()
        val encoded = MotionPhotoCodec.create(jpeg, source.readBytes())
        check(MotionPhotoCodec.parse(encoded) != null)
        motionPhoto.writeBytes(encoded)
        check(TrailerMotionChoice.available(app, uri)) {
            val direct = runCatching { LocalMotionPhotoReader.inspect(app, uri).toString() }.getOrElse { it.toString() }
            val features = listOf("http://apache.org/xml/features/disallow-doctype-decl", "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities").map { key ->
                runCatching { javax.xml.parsers.DocumentBuilderFactory.newInstance().setFeature(key, key.contains("disallow")) }.exceptionOrNull()?.message ?: "supported"
            }
            val metadata = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")!!.use { afd ->
                val reader = android.media.MediaMetadataRetriever()
                try { reader.setDataSource(afd.fileDescriptor, motionPhoto.length() - source.length(), source.length())
                    reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION) } finally { reader.release() }
            } }.getOrNull()
            "Motion reader=$direct, XML features=$features, embedded video duration=$metadata"
        }
        withContext(Dispatchers.Main) { model.startLocalMediaTrailer(listOf(uri)) }
        suspend fun awaitSaved() = withTimeout(60_000) { model.state.first { state ->
            check(state.trailer?.error == null) { state.trailer?.error.orEmpty() }
            state.trailer?.prepared == true && state.trailer?.saveState == EditorSaveState.SAVED
        }.trailer!! }
        val first = awaitSaved()
        draftId = checkNotNull(first.draftId)
        check(TrailerMotionChoice.originalUri(first.sources.single()) == uri)
        withContext(Dispatchers.Main) { model.editorChooseMotionPhoto(first.sources.single(), uri, true) }
        val moved = awaitSaved()
        check(moved.sources.single().motionChoice == "video" && !moved.sources.single().isImage)
        withContext(Dispatchers.Main) { model.editorChooseMotionPhoto(moved.sources.single(), uri, false) }
        val photo = awaitSaved()
        check(photo.sources.single().motionChoice == "still" && photo.sources.single().isImage)
        withContext(Dispatchers.Main) { model.editorUndo() }
        val undone = awaitSaved()
        check(undone.sources.single().motionChoice == "video" && undone.sources.single().file.isFile)
        withContext(Dispatchers.Main) { model.suspendTrailerDraft() }
        val saved = TrailerDraftStore.getAllDrafts().single { it.id == draftId }
        withContext(Dispatchers.Main) { model.resumeTrailerDraft(saved) }
        val reopened = checkNotNull(model.state.value.trailer)
        check(reopened.sources.single().motionChoice == "video" && !reopened.sources.single().isImage && reopened.sources.single().file.isFile)
        if (motionOnly) return "PASS real JPEG/XMP+MP4 via content URI → same draft → video → still → undo → saved motion reopened"
        return "PASS confirmed raw hidden after forced destination failure, retry restored a trimmed candidate and deleted raw; genuine JPEG/XMP+MP4 container selected from content URI, video to still to undo, video choice and media reopened in original project"
    } finally {
        val owned = TrailerDraftStore.getAllDrafts().firstOrNull { it.id == draftId || it.sources.singleOrNull()?.originKey == "local:$uri" }
        if (owned != null) {
            withContext(Dispatchers.Main) { if (model.state.value.trailer?.draftId == owned.id) model.suspendTrailerDraft() }
            check(TrailerDraftStore.removeDraft(owned))
        }
        root.deleteRecursively()
    }
}
