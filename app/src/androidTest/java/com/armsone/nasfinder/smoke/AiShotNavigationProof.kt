package com.armsone.nasfinder.smoke

import android.Manifest
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.FrameLayout
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.core.app.ActivityOptionsCompat
import com.armsone.nasfinder.MainActivity
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.aishot.*
import com.armsone.nasfinder.model.AppTheme
import com.armsone.nasfinder.ui.*
import com.armsone.nasfinder.ui.theme.NasFinderTheme
import kotlinx.coroutines.*
import java.io.File
import java.util.UUID

/** Reads only this run's dialog. The capture route has denied camera/audio access and no system permission launcher. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal suspend fun shotNavigationProof(inst: Instrumentation, labelOnly: Boolean = false): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val external = checkNotNull(app.getExternalFilesDir(null))
    val input = File(external,"nasfinder-2451-nav-synthetic.mp4")
    check(input.isFile)
    val scratch = File(app.cacheDir,"aishot-proof-${UUID.randomUUID()}").apply { check(mkdir()) }
    val target = AiShotTarget(scratch,null,null,false,false)
    check(target.directory.mkdirs())
    val existing = input.copyTo(File(target.directory,"aishot-10001-0-${UUID.randomUUID()}.mp4"))
    val result = File(external,"nasfinder-2451-nav.png")
    val prefNames = mutableSetOf<String>()
    val activity = inst.startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    try {
        withContext(Dispatchers.Main) {
            val noHardware = object : ContextWrapper(activity) {
                override fun checkPermission(permission: String, pid: Int, uid: Int): Int =
                    if (permission == Manifest.permission.CAMERA || permission == Manifest.permission.RECORD_AUDIO) PackageManager.PERMISSION_DENIED
                    else super.checkPermission(permission,pid,uid)
                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                    val isolated = scratch.name + "-" + name
                    prefNames.add(isolated)
                    return app.getSharedPreferences(isolated,Context.MODE_PRIVATE)
                }
            }
            check(androidx.core.content.ContextCompat.checkSelfPermission(noHardware, Manifest.permission.CAMERA) == PackageManager.PERMISSION_DENIED)
            val permissionOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I,O> onLaunch(requestCode: Int,contract: ActivityResultContract<I,O>,input: I,options: ActivityOptionsCompat?) {
                        check(contract is ActivityResultContracts.RequestMultiplePermissions)
                        dispatchResult(requestCode, emptyMap<String,Boolean>())
                    }
                }
            }
            val oldWindows = WindowInspector.getGlobalWindowViews().toSet()
            val host = FrameLayout(activity).apply { visibility=View.INVISIBLE }
            val decor = activity.window.decorView as ViewGroup
            val frame = BroadcastFrameClock()
            val recomposer = Recomposer(coroutineContext + frame)
            val runner = launch(frame) { recomposer.runRecomposeAndApplyChanges() }
            val model = NasFinderViewModel(app)
            model.selectMainDestination(MainNavigationDestination.VIDEO)
            val original = model.state.value.screen to model.state.value.activeMainTab
            model.aiShotTarget.value=target
            var largeText by mutableStateOf(false)
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent {
                    val current by model.aiShotTarget.collectAsState()
                    NasFinderTheme(AppTheme.LIGHT,model.state.value.iconPack) {
                        current?.let { destination ->
                            AiShotReview(destination,{ model.aiShotTarget.value=null },{error("unexpected adoption")}) { departure, leave ->
                                CompositionLocalProvider(LocalContext provides noHardware, LocalActivityResultRegistryOwner provides permissionOwner) {
                                    val scale = LocalDensity.current
                                    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
                                        val frameWidth = if(largeText) Modifier.widthIn(max=320.dp) else Modifier
                                        Box(frameWidth.fillMaxSize()) {
                                            CompositionLocalProvider(LocalDensity provides if(largeText) Density(scale.density,2f) else scale) {
                                                AiShotRoute("qa",departure,leave,destination.directory)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            host.addView(view,FrameLayout.LayoutParams(600,1000))
            decor.addView(host,ViewGroup.LayoutParams(600,1000))
            try {
                fun match(node:SemanticsNode, label:String):SemanticsNode? {
                    if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
                    return node.children.firstNotNullOfOrNull { match(it,label) }
                }
                fun find(view:View,label:String):SemanticsNode? {
                    if(view is RootForTest) match(view.semanticsOwner.rootSemanticsNode,label)?.let{return it}
                    return (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it),label) } }
                }
                suspend fun node(label:String):Pair<View,SemanticsNode> = withTimeout(12_000) {
                    var found:Pair<View,SemanticsNode>?=null
                    while(found==null) {
                        frame.sendFrame(System.nanoTime());delay(40)
                        found=WindowInspector.getGlobalWindowViews().asSequence().filterNot(oldWindows::contains)
                            .firstNotNullOfOrNull { window -> find(window,label)?.let{window to it} }
                    }
                    found
                }
                suspend fun tap(label:String) { check(node(label).second.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()==true) { label } }
                tap("촬영 시작")
                val (window,exit)=node("AiShot 나가기")
                val candidates=node("후보 보기").second
                check(exit.boundsInRoot.left < candidates.boundsInRoot.left)
                node("권한 필요")
                node("권한 허용")
                check(find(window,"감지 중") == null && find(window,"앱 설정 열기") == null)
                val bitmap=Bitmap.createBitmap(window.width,window.height,Bitmap.Config.ARGB_8888)
                try { check(!result.exists()); window.draw(Canvas(bitmap)); result.outputStream().use {check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))} } finally {bitmap.recycle()}
                if (labelOnly) {
                    largeText = true
                    repeat(8) { frame.sendFrame(System.nanoTime()); delay(35) }
                    val left=node("AiShot 나가기").second
                    val right=node("후보 보기").second
                    check(left.boundsInRoot.right <= right.boundsInRoot.left)
                    val enlarged=Bitmap.createBitmap(window.width,window.height,Bitmap.Config.ARGB_8888)
                    val output=File(external,"nasfinder-246-aishot-large.png")
                    try { check(!output.exists());window.draw(Canvas(enlarged));output.outputStream().use {check(enlarged.compress(Bitmap.CompressFormat.PNG,100,it))} }
                    finally { enlarged.recycle() }
                    for (button in listOf(left,right)) {
                        val layouts=mutableListOf<TextLayoutResult>()
                        check(button.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)==true)
                        check(layouts.isNotEmpty() && layouts.none { it.hasVisualOverflow }) { layouts.joinToString { "${it.layoutInput.text.text} ${it.size} lines=${it.lineCount} width=${it.didOverflowWidth} height=${it.didOverflowHeight} constraints=${it.layoutInput.constraints}" } }
                    }
                    return@withContext
                }
                tap("후보 보기")
                node("촬영 후보 1개")
                check(model.aiShotTarget.value==target && target.files().single()==existing)
                tap("다시 촬영")
                node("후보 보기")
                tap("AiShot 나가기")
                withTimeout(8_000) { while(model.aiShotTarget.value!=null) { frame.sendFrame(System.nanoTime()); delay(40) } }
                check(model.state.value.screen to model.state.value.activeMainTab == original)
                check(existing.readBytes().contentEquals(input.readBytes()))
                val pending=AiShotDeparture()
                pending.request(AiShotDestination.EXIT)
                pending.request(AiShotDestination.CANDIDATES)
                check(pending.takeIfReady(true,false)==null && pending.takeIfReady(false,true)==null)
                check(pending.takeIfReady(false,false)==AiShotDestination.EXIT && pending.takeIfReady(false,false)==null)
            } finally {
                view.disposeComposition(); decor.removeView(host); recomposer.cancel(); runner.cancel()
            }
        }
        if(labelOnly) return "PASS actual camera-denied controls read AiShot 나가기 and 후보 보기, separated at 320dp with fontScale 2 and neither text layout overflows."
        return "PASS real capture UI with camera and microphone denied. Left Exit and right Candidates separate. Candidates → same 1 synthetic clip → capture again → Exit restored video entry. Confirmed clip bytes preserved. Pending capture/save defers first action and delivers only once."
    } finally {
        withContext(Dispatchers.Main) { activity.finish() }
        prefNames.forEach(app::deleteSharedPreferences)
        check(scratch.deleteRecursively())
    }
}
