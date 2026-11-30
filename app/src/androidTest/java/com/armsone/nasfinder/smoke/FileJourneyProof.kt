package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.armsone.nasfinder.MainActivity
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.model.AppTheme
import com.armsone.nasfinder.ui.*
import com.armsone.nasfinder.ui.theme.NasFinderTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** Exercise the visible local-folder row and viewer close without drawing the user's desktop or other folders. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal suspend fun fileJourneyProof(inst: Instrumentation, folderOnly: Boolean = false): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val output = checkNotNull(app.getExternalFilesDir(null))
    val id = UUID.randomUUID()
    val folder = "연습 폴더 " + id.toString().take(6)
    val ownFolder = app.inbox.createFolder(folder, isPrivate = false)
    val name = "호숫가 산책.jpg"
    val picture = Bitmap.createBitmap(800, 520, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val canvas = Canvas(picture)
    canvas.drawColor(Color.rgb(248,230,193))
    paint.color = Color.rgb(225,142,86); canvas.drawCircle(569f,124f,56f,paint)
    paint.color = Color.rgb(59,107,92); canvas.drawOval(-115f,199f,510f,604f,paint)
    paint.color = Color.rgb(36,82,76); canvas.drawOval(272f,243f,955f,563f,paint)
    paint.color = Color.rgb(93,143,146); canvas.drawRect(0f,368f,800f,520f,paint)
    val bytes = ByteArrayOutputStream().use { out ->
        check(picture.compress(Bitmap.CompressFormat.JPEG, 92, out)); out.toByteArray()
    }
    picture.recycle()
    val record = bytes.inputStream().use { app.inbox.import(name, "image/jpeg", it, id=id, destinationSubdirectory=folder, isPrivate=false) }
    val activity = inst.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    var projectId: String? = null
    var savedId: UUID? = null
    try {
        withContext(Dispatchers.Main) {
            model.selectMainDestination(MainNavigationDestination.VIDEO)
            model.show(Screen.PhotoSelection)
            model.closePhotoSelection()
            check(model.state.value.activeMainTab == MainNavigationDestination.VIDEO)
            model.selectMainDestination(MainNavigationDestination.FINDER)
            model.show(Screen.Inbox)
            model.refreshInbox()
            val file = withTimeout(15_000) { model.state.first { s -> s.inboxFiles.any { it.id == id } }.inboxFiles.single { it.id == id } }
            val host = FrameLayout(activity).apply { visibility = View.INVISIBLE }
            val decor = activity.window.decorView as ViewGroup
            val frame = BroadcastFrameClock()
            val recomposer = Recomposer(coroutineContext + frame)
            val runner = launch(frame) { recomposer.runRecomposeAndApplyChanges() }
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    val state by model.state.collectAsState()
                    val config = Configuration(activity.resources.configuration).apply { screenWidthDp=375;screenHeightDp=760;smallestScreenWidthDp=375 }
                    CompositionLocalProvider(LocalConfiguration provides config, LocalDensity provides Density(1.5f)) {
                        NasFinderTheme(AppTheme.LIGHT, state.iconPack) {
                            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                              Box {
                                InboxScreen(AppState(inboxFiles=listOf(file),initialInboxSubpath=folder),model)
                                state.imagePreview?.let { preview ->
                                    BuiltInPreviewScreen(preview,model::closeImagePreview,{}, {}, {}, {}, {}, {},null)
                                }
                              }
                            }
                        }
                    }
                }
            }
            val w=563; val h=1140
            host.addView(view,FrameLayout.LayoutParams(w,h))
            decor.addView(host,ViewGroup.LayoutParams(w,h))
            try {
                suspend fun advance() {
                    frame.sendFrame(System.nanoTime())
                    host.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    host.layout(0,0,w,h); delay(50)
                }
                fun textNode(node:SemanticsNode,label:String):SemanticsNode? {
                    val text=node.config.getOrNull(SemanticsProperties.Text)
                    if (text?.any { it.text==label }==true && node.config.getOrNull(SemanticsActions.OnClick)!=null) return node
                    return node.children.firstNotNullOfOrNull { textNode(it,label) }
                }
                fun inView(v:View,label:String):SemanticsNode? {
                    if (v is RootForTest) return textNode(v.semanticsOwner.rootSemanticsNode,label)
                    return if(v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { inView(v.getChildAt(it),label) } else null
                }
                suspend fun visible(label:String):SemanticsNode = withTimeout(12_000) {
                    var node: SemanticsNode?=null
                    while(node==null) { advance();node=inView(view,label) }
                    node
                }
                suspend fun tap(label:String) { check(visible(label).config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()==true) { label } }
                fun capture(suffix:String) {
                    val target=File(output,"nasfinder-246-$suffix.png")
                    check(!target.exists());val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                    try { view.draw(Canvas(image));target.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }
                    finally { image.recycle() }
                }
                visible("검색"); visible(name); capture("folder")
                if (folderOnly) {
                    check(inView(view,"웹으로 파일 주고받기")==null && inView(view,"서버 열기")==null)
                    return@withContext
                }
                tap("검색")
                visible(name); tap(name)
                withTimeout(15_000) { model.state.first { it.imagePreview?.cachedFile==file.file } }
                visible("닫기"); repeat(3) {advance()}; capture("preview"); tap("닫기")
                check(model.state.value.imagePreview==null && model.state.value.screen==Screen.Inbox)
                visible(name)
                check(file.file.readBytes().contentEquals(bytes))
                model.exitToMainRoot()
                check(model.state.value.activeMainTab==MainNavigationDestination.FINDER)
            } finally {
                view.disposeComposition(); decor.removeView(host); recomposer.cancel();runner.cancel()
            }
        }
        if (folderOnly) return "PASS native 375dp PhoneHard subfolder shows synthetic file and Search; inactive web sharing is absent."
        val input = model.state.value.inboxFiles.single { it.id == id }
        withContext(Dispatchers.Main) { model.chooseMediaForVideo(); model.startLocalMediaTrailer(listOf(android.net.Uri.fromFile(input.file))) }
        val draft = withTimeout(45_000) { model.state.first { s -> s.trailer?.let { it.prepared && it.saveState==EditorSaveState.SAVED }==true }.trailer!! }
        projectId = checkNotNull(draft.draftId)
        check(draft.displayTitle.startsWith("영화 편집") && !draft.isTrailerPreview)
        withContext(Dispatchers.Main) { activity.finish() }
        inst.waitForIdleSync()
        captureDraftTiming(inst,app,model,draft,output)
        withContext(Dispatchers.Main) { model.exportEditorProject(saveToPhoneHard=true) }
        val saved=withTimeout(90_000) { model.state.first { s ->
            val t=s.trailer
            check(t?.error==null && t?.export?.error==null) { t?.error ?: t?.export?.error.orEmpty() }
            t?.saved==true && t.outputRevision==t.revision
        } }
        savedId=UUID.fromString(File(draft.directory,"phonehard-save.receipt").readLines()[1])
        val movie=saved.inboxFiles.single {it.id==savedId}
        check(movie.originalFilename.endsWith("-영화.mp4") && movie.file.length()>0)
        withContext(Dispatchers.Main) { model.openSavedMovie(saved.trailer!!.movieEditOwner()) }
        withTimeout(10_000) { model.state.first { it.imagePreview?.cachedFile==movie.file } }
        withContext(Dispatchers.Main) { model.closeImagePreview();model.suspendTrailerDraft();model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(projectId))) }
        check(model.state.value.trailer?.displayTitle==draft.displayTitle)
        return "PASS movie entry → 영화 편집 → phone-hard save → matching -영화.mp4 reopens; draft reopens with original title. 375dp native PhoneHard folder → visible Search → synthetic image row → decoded preview → Close restored folder, Finder root. Movie → HanYang → original movie tab. Original JPEG bytes preserved."
    } finally {
        withContext(Dispatchers.Main) { activity.finish() }
        withContext(Dispatchers.Main) { if (projectId!=null && model.state.value.trailer?.draftId==projectId) model.suspendTrailerDraft() }
        projectId?.let { TrailerDraftStore.draft(it) }?.let { check(TrailerDraftStore.removeDraft(it)) }
        savedId?.let { check(app.inbox.delete(it)) }
        check(app.inbox.delete(record.id));check(!ownFolder.exists() || ownFolder.delete())
    }
}
