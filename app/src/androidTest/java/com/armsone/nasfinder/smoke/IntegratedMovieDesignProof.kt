package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.*
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.FileProvider
import com.armsone.nasfinder.MainActivity
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.model.AppTheme
import com.armsone.nasfinder.ui.*
import com.armsone.nasfinder.ui.theme.NasFinderTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Paints only an app-owned, invisible ComposeView containing synthetic state, without capturing the device screen. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal suspend fun integratedMovieDesignProof(inst: Instrumentation, entryOnly: Boolean = false, screensOnly: Boolean = false, homeModes: Boolean = false, chromeHome: Boolean = false): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val directory = checkNotNull(app.getExternalFilesDir(null))
    val source = File(directory, "nasfinder-qa-20261130-aishot-synthetic.mp4")
    check(source.isFile)
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    val scratch = File(app.cacheDir, "shares/qa-${UUID.randomUUID()}").apply { check(mkdirs()) }
    val identifiers = mutableSetOf<UUID>()
    val uriFor = { file: File -> FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", file) }
    fun digest(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
    fun distinguish(file: File) {
        DataOutputStream(java.io.FileOutputStream(file, true)).use { output ->
            output.writeInt(24); output.writeBytes("free"); output.writeLong(UUID.randomUUID().mostSignificantBits); output.writeLong(UUID.randomUUID().leastSignificantBits)
        }
    }
    val name = "확인용 영화-${UUID.randomUUID()}.mp4"
    try {
        val first = source.copyTo(File(scratch, "first/$name").also { it.parentFile!!.mkdirs() })
        distinguish(first)
        val hash = digest(first)
        val second = first.copyTo(File(scratch, "second/$name").also { it.parentFile!!.mkdirs() })
        distinguish(second)
        suspend fun import(file: File, privateCopy: Boolean): HanClipFinishedMovieImport.Result {
            val result = HanClipFinishedMovieImport.save(app, uriFor(file), privateCopy)
            if (!result.alreadyPresent) identifiers += result.id
            return result
        }
        if (!entryOnly && !screensOnly && !homeModes && !chromeHome) {
            val adopted = import(first, false)
            check(!adopted.alreadyPresent && import(first, false).id == adopted.id)
            val concurrent = coroutineScope { List(2) { async { HanClipFinishedMovieImport.save(app, uriFor(first), false) } }.awaitAll() }
            check(concurrent.all { it.alreadyPresent && it.id == adopted.id })
            val other = import(second, false)
            val hidden = import(first, true)
            check(!other.alreadyPresent && !hidden.alreadyPresent && setOf(adopted.id, other.id, hidden.id).size == 3)
            check(import(first, true).id == hidden.id && digest(first) == hash)
            val owned = app.inbox.allRecords().filter { it.id in identifiers }
            check(owned.size == 3 && owned.single { it.id == hidden.id }.isPrivate)
            check(owned.filterNot { it.id == hidden.id }.map { it.storedFilename }.distinct().size == 2)
            check(digest(app.inbox.file(owned.single { it.id == adopted.id })) == hash)
            withContext(Dispatchers.Main) {
                model.refreshInbox()
                val item = model.state.value.inboxFiles.single { it.id == adopted.id }
                model.previewInboxFile(item)
            }
            withTimeout(10_000) { model.state.first { it.imagePreview?.kind == BuiltInPreviewKind.VIDEO } }
            withContext(Dispatchers.Main) { model.closeImagePreview() }

        }
        val registry = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    check(contract is androidx.activity.result.contract.ActivityResultContracts.OpenDocument)
                    dispatchResult(requestCode, android.app.Activity.RESULT_OK, Intent().setData(uriFor(first)))
                }
            }
        }
        val reader = MediaMetadataRetriever()
        val cover = try { reader.setDataSource(first.path); checkNotNull(reader.getScaledFrameAtTime(500000, MediaMetadataRetriever.OPTION_CLOSEST, 160, 120)) }
        finally { reader.release() }
        val sourceRow = TrailerSource(0, name, first, 3.6, 1080, 1440, AudioAnalysisResult(emptyList(), 0.0), cover)
        val draft = TrailerDraft(isMusicOverlayMode = false, directory = scratch, sources = listOf(sourceRow), total = 3.6,
            clipLength = 3.6, photoClipLength = 1.0, format = TrailerFormat.ORIGINAL, musicTrack = null,
            musicPolicy = TrailerMusicPolicy.LOOP_MUSIC, musicFitCount = 1, output = first, customTitle = "연습장에서 만난 스윙")
        val list = listOf(draft) to null
        val seenCapture = CompletableDeferred<() -> Unit>()
        val verified = mutableListOf<String>()
        val activity = inst.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val sizes = if (chromeHome) listOf(375 to 760, 805 to 825, 320 to 760, 375 to 761) else if (homeModes) listOf(375 to 760, 805 to 825, 320 to 760) else listOf(375 to 760, 805 to 825)
            for ((width, height) in sizes) {
                val darkPreview = chromeHome && height == 761
                for (movie in if (homeModes || chromeHome) listOf(false) else listOf(false, true)) {
                    val out = File(directory, if (chromeHome) "nasfinder-2462-$width-${if (darkPreview) "dark" else "light"}.png" else if (homeModes) "nasfinder-2461-$width-home.png" else "nasfinder-qa-20261130-$width-${if (movie) "movie" else "home"}.png")
                    if (entryOnly && movie && width == 805) continue
                    if (!entryOnly || !movie) check(!out.exists())
                    val bitmap = withContext(Dispatchers.Main) {
                        val host = FrameLayout(activity).apply { visibility = View.INVISIBLE }
                        val decor = activity.window.decorView as ViewGroup
                        val frame = BroadcastFrameClock()
                        val recomposer = Recomposer(coroutineContext + frame)
                        val runner = launch(frame) { recomposer.runRecomposeAndApplyChanges() }
                        val view = ComposeView(activity).apply {
                            setParentCompositionContext(recomposer)
                            setContent {
                                val config = Configuration(activity.resources.configuration).apply {
                                    screenWidthDp = width; screenHeightDp = height; smallestScreenWidthDp = minOf(width, height)
                                    orientation = if (width > height) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                                }
                                val active = if (movie) MainNavigationDestination.VIDEO else MainNavigationDestination.HOME
                                val state = AppState(theme = if (darkPreview) AppTheme.NIGHT else AppTheme.LIGHT, activeMainTab = active, trailerDraftCount = 1)
                                CompositionLocalProvider(LocalDensity provides Density(1.5f, if ((homeModes || chromeHome) && width == 320) 2f else 1f), LocalConfiguration provides config, LocalActivityResultRegistryOwner provides registry) {
                                    NasFinderTheme(state.theme, state.iconPack) {
                                        PorcelainWideHost(state, model, activeRoot = active) {
                                            if (movie) PorcelainVideoHub(state, model, draftList = list)
                                            else PorcelainPhoneHome(state, model, {}, {}, {}, {}, {}, {}, recent = list)
                                            if (homeModes) {
                                                val target by model.aiShotTarget.collectAsState()
                                                target?.let { destination ->
                                                    AiShotReview(destination, onDismiss = { model.aiShotTarget.value = null }, onAccept = {}) { _, leave ->
                                                        SideEffect { seenCapture.complete { leave(com.armsone.nasfinder.aishot.AiShotDestination.EXIT) } }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val w = (width * 1.5f).toInt(); val h = (height * 1.5f).toInt()
                        host.addView(view, FrameLayout.LayoutParams(w, h))
                        decor.addView(host, ViewGroup.LayoutParams(w, h))
                        try {
                            val wSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
                            val hSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                            repeat(10) {
                                frame.sendFrame(System.nanoTime())
                                host.measure(wSpec, hSpec); host.layout(0, 0, w, h)
                                delay(30)
                            }
                            fun invokeLabel(views: List<View>, label: String): Boolean {
                                    fun activate(node: SemanticsNode): Boolean {
                                        val text = node.config.getOrNull(SemanticsProperties.Text)
                                        val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
                                        if (action != null && text?.any { it.text == label } == true) return action()
                                        return node.children.any(::activate)
                                    }
                                    fun inspect(v: View): Boolean {
                                        if (v is RootForTest && activate(v.semanticsOwner.rootSemanticsNode)) return true
                                        return v is ViewGroup && (0 until v.childCount).any { inspect(v.getChildAt(it)) }
                                    }
                                    return views.any(::inspect)
                                }
                            if (homeModes && width == 375) {
                                val photo1 = File(scratch, "연습 1.jpg")
                                photo1.outputStream().use { check(cover.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
                                val photo2 = photo1.copyTo(File(scratch, "연습 2.jpg"))
                                val photoUris = listOf(uriFor(photo1), uriFor(photo2))
                                val fingerprints = listOf(photo1, photo2).map(::digest)
                                val ids = mutableSetOf<String>()
                                try {
                                    check(invokeLabel(listOf(view), "여행"))
                                    val cancelled = model.state.value.screen as Screen.LocalPhotoLibrary
                                    model.exitToMainRoot()
                                    check(model.state.value.activeMainTab == MainNavigationDestination.HOME && model.state.value.screen == Screen.Dashboard)
                                    for (preset in listOf(MoviePresetChoice.DAILY, MoviePresetChoice.GOLF, MoviePresetChoice.TRAVEL)) {
                                        check(invokeLabel(listOf(view), preset.title))
                                        val route = model.state.value.screen as Screen.LocalPhotoLibrary
                                        check(route.moviePreset == preset && route.initialIntent == LocalMediaEditIntent.TRAILER &&
                                            route.homeSelectionId != null && route.homeSelectionId != cancelled.homeSelectionId)
                                        val selected = if (preset == MoviePresetChoice.GOLF) photoUris + uriFor(first) else photoUris
                                        model.startLocalMediaTrailer(selected)
                                        val session = withTimeout(55_000) { model.state.first {
                                            check(it.trailer?.error == null) { it.trailer?.error.orEmpty() }
                                            it.trailer?.saveState == EditorSaveState.SAVED
                                        }.trailer!! }
                                        val id = checkNotNull(session.draftId)
                                        ids += id
                                        val saved = checkNotNull(TrailerDraftStore.draft(id))
                                        val project = checkNotNull(session.editor)
                                        val kept = project.scenes.filterNot { it.excluded }
                                        val photos = kept.filter { scene -> session.sources.single { it.id == scene.sourceId }.isImage }
                                        check(photos.size == if (preset == MoviePresetChoice.TRAVEL) 1 else 2) { "photo count ${preset.name} ${photos.size}" }
                                        check(photos.all { it.length == preset.clipSeconds } && kept.all { it.sourceVolume == 1f })
                                        check(project.budgetTarget == null && project.personalMark?.text?.isNotBlank() == true && project.logoMark == null)
                                        check(project.personalMark?.effectiveFontName == if (preset == MoviePresetChoice.TRAVEL) "gowun_batang" else "poppins")
                                        check(session.musicTrack?.name == preset.music?.title)
                                        check(project.outroCard.enabled == (preset == MoviePresetChoice.TRAVEL))
                                        if (project.outroCard.enabled) check(project.outroCard.travelTheme == EndingInfoCardTheme.TreasureMap)
                                        model.suspendTrailerDraft()
                                        model.resumeTrailerDraft(saved)
                                        val reopened = checkNotNull(model.state.value.trailer)
                                        check(reopened.draftId == id && reopened.editor?.scenes == project.scenes && reopened.editor?.personalMark == project.personalMark)
                                        check(reopened.musicTrack?.name == session.musicTrack?.name && reopened.totalDuration == session.totalDuration)
                                        verified += "${preset.title}=${photos.size}×${preset.clipSeconds}s photo + ${kept.size-photos.size} video, protected=${kept.count { it.automationProtected }}, total=${session.totalDuration}, music=${session.musicTrack?.name}, ending=${project.outroCard.travelTheme}"
                                        model.suspendTrailerDraft()
                                        model.exitToMainRoot()
                                        check(model.state.value.activeMainTab == MainNavigationDestination.HOME)
                                    }
                                    check(listOf(photo1, photo2).map(::digest) == fingerprints && digest(first) == hash)
                                    check(invokeLabel(listOf(view), "AI샷"))
                                    check(model.aiShotTarget.value?.startInCapture == true)
                                    withTimeout(10_000) { while (!seenCapture.isCompleted) { frame.sendFrame(System.nanoTime()); delay(30) } }
                                    seenCapture.await().invoke()
                                    check(model.aiShotTarget.value == null && model.state.value.activeMainTab == MainNavigationDestination.HOME)
                                } finally {
                                    model.state.value.trailer?.takeIf { current -> current.sources.any { source -> photoUris.any { source.originKey == "local:$it" } } }?.let { current ->
                                        current.draftId?.let(ids::add); model.suspendTrailerDraft()
                                    }
                                    ids.forEach { id -> TrailerDraftStore.draft(id)?.let { check(TrailerDraftStore.removeDraft(it)) } }
                                }
                                repeat(3) { frame.sendFrame(System.nanoTime()); delay(25) }
                            }
                            if (entryOnly && movie) {
                                val before = android.view.inspector.WindowInspector.getGlobalWindowViews().toSet()
                                check(invokeLabel(listOf(view), "영화 도구 더 보기"))
                                frame.sendFrame(System.nanoTime()); delay(50)
                                check(invokeLabel(listOf(view), "한클립 완성본 가져오기")) { "영화 홈에서 가져오기 진입 실패" }
                                suspend fun inDialog(label: String) {
                                    withTimeout(10_000) {
                                        do {
                                            frame.sendFrame(System.nanoTime()); delay(40)
                                            val added = android.view.inspector.WindowInspector.getGlobalWindowViews().filterNot(before::contains)
                                        } while (!invokeLabel(added, label))
                                    }
                                }
                                inDialog("MP4 선택")
                                inDialog("완성본 재생")
                                val preview = withTimeout(10_000) { model.state.first { it.imagePreview?.kind == BuiltInPreviewKind.VIDEO }.imagePreview!! }
                                check(digest(preview.cachedFile) == hash && digest(first) == hash)
                                model.closeImagePreview()
                            }
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                                val canvas = Canvas(bmp); canvas.drawColor(android.graphics.Color.WHITE); view.draw(canvas)
                            }
                        } finally {
                            view.disposeComposition(); decor.removeView(host); recomposer.cancel(); runner.cancel()
                        }
                    }
                    try { if (!entryOnly || !movie) out.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } } finally { bitmap.recycle() }
                }
            }
        } finally { withContext(Dispatchers.Main) { activity.finish() }; cover.recycle() }
        if (chromeHome) return "PASS actual home rendered in 375 and 805dp, 320dp with 2× type, and 375dp dark. Synthetic content only."
        if (homeModes) return "PASS real Home actions, new media selection, cancel/home/re-enter, three separate autosaved/reopened projects; " +
            verified.joinToString("; ") + "; AIshot direct capture branch (camera-free fixture) → Exit → Home. Original files unchanged. 375/805/320-large rendered."
        if (screensOnly) return "PASS final app-owned native 375/805dp home and movie layout captured"
        if (entryOnly) return "PASS app movie hub action → import dialog → controlled OpenDocument URI result → completion action → original phone-hard preview decoded matching SHA-256; compact/wide home re-rendered"
        return "PASS own window content 375/805dp home and movies; 2 equal concurrent imports reuse public copy, different same-name content retained, private duplicate isolated, original bytes intact, reopened through phone-hard video preview"
    } finally {
        app.inbox.allRecords().filter { it.originalFilename == name }.forEach { identifiers += it.id }
        identifiers.forEach { check(app.inbox.delete(it)) }
        scratch.deleteRecursively()
    }
}
