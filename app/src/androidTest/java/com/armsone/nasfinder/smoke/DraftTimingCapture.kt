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

internal suspend fun captureDraftTiming(inst:Instrumentation, app:NasFinderApplication,model:NasFinderViewModel,session:TrailerSession,root:File,focus:Long?=null,durationPanel:Boolean=false,largeOnly:Boolean=false,overview:Boolean=false,checkDialog:Boolean=true) {
    val activity=inst.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    try {
        for ((width,height) in if(largeOnly) listOf(320 to 350) else listOf(375 to 720,805 to 660)) {
            val out=File(root,if (overview) "nasfinder-2471-overview-$width.png" else if (largeOnly) "nasfinder-247-large-short.png" else if (durationPanel) "nasfinder-247-timing-$width.png" else "nasfinder-245-timing-$width.png")
            check(!out.exists())
            val bmp=withContext(Dispatchers.Main) {
                        val host = FrameLayout(activity).apply { visibility = View.INVISIBLE }
                        val decor = activity.window.decorView as ViewGroup
                        val frame = BroadcastFrameClock()
                        val recomposer = Recomposer(coroutineContext + frame)
                        val runner = launch(frame) { recomposer.runRecomposeAndApplyChanges() }
                        var cancelled = false
                        val view = ComposeView(activity).apply {
                            setParentCompositionContext(recomposer)
                            setContent {
                                val config = Configuration(activity.resources.configuration).apply {
                                    screenWidthDp = width; screenHeightDp = height; smallestScreenWidthDp = minOf(width, height)
                                    orientation = if (width > height) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                                }
                                CompositionLocalProvider(LocalDensity provides Density(1.5f, if(largeOnly) 2f else 1f), LocalConfiguration provides config) {
                                    NasFinderTheme(AppTheme.LIGHT, model.state.value.iconPack) {
                                        androidx.compose.material3.Surface {
                                            if (durationPanel || largeOnly) DraftDurationPane(session,model){cancelled=true}
                                            else AdaptiveEditorWorkspace(session,model,{},false,{})
                                        }
                                    }
                                }
                            }
                        }
                        val w = (width * 1.5f).toInt(); val h = (height * 1.5f).toInt()
                        host.addView(view, FrameLayout.LayoutParams(w, h))
                        decor.addView(host, ViewGroup.LayoutParams(w, h))

                val ws=View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY)
                val hs=View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY)
                try {
                    repeat(10){ frame.sendFrame(System.nanoTime()); host.measure(ws,hs);host.layout(0,0,w,h);delay(24) }
                    if (largeOnly) {
                        fun tree(v:View):SemanticsNode? {
                            if(v is RootForTest) return v.semanticsOwner.rootSemanticsNode
                            if(v is ViewGroup) for(i in 0 until v.childCount) tree(v.getChildAt(i))?.let{return it}
                            return null
                        }
                        fun find(node:SemanticsNode, match:(SemanticsNode)->Boolean):SemanticsNode? {
                            if(match(node)) return node
                            return node.children.firstNotNullOfOrNull {find(it,match)}
                        }
                        fun rootNode()=checkNotNull(tree(view))
                        val fields=mutableListOf<SemanticsNode>()
                        fun fieldsOf(node:SemanticsNode) {
                            if(node.config.getOrNull(SemanticsActions.SetText)!=null) fields+=node
                            node.children.forEach(::fieldsOf)
                        }
                        fieldsOf(rootNode())
                        check(fields.size==2)
                        check(fields.last().config.getOrNull(SemanticsActions.SetText)?.action?.invoke(androidx.compose.ui.text.AnnotatedString("12"))==true)
                        val scroll=checkNotNull(find(rootNode()){it.config.getOrNull(SemanticsActions.ScrollBy)!=null})
                        check(scroll.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f,10000f)==true)
                        repeat(25){frame.sendFrame(System.nanoTime());host.measure(ws,hs);host.layout(0,0,w,h);delay(32)}
                        val apply=checkNotNull(find(rootNode()){n -> n.config.getOrNull(SemanticsProperties.Text)?.any{it.text=="이 결과 적용"}==true})
                        val bounds=apply.boundsInRoot
                        check(bounds.height >= 44*1.5f && bounds.top>=0 && bounds.bottom<=h+1) { "apply outside short window: $bounds" }
                    } else if (durationPanel) {
                        fun action(node: SemanticsNode, label:String): Boolean {
                            if(node.config.getOrNull(SemanticsProperties.Text)?.any { it.text==label }==true &&
                                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()==true) return true
                            return node.children.any { action(it,label) }
                        }
                        fun tap(v:View,label:String):Boolean {
                            if(v is RootForTest && action(v.semanticsOwner.rootSemanticsNode,label)) return true
                            return v is ViewGroup && (0 until v.childCount).any { tap(v.getChildAt(it),label) }
                        }
                        suspend fun paint() {
                            frame.sendFrame(System.nanoTime());host.measure(ws,hs);host.layout(0,0,w,h);delay(35)
                        }
                        check(tap(view,"한 곡 길이 · 0:06.5")); repeat(4) { paint() }
                        check(tap(view,"하이라이트")); repeat(6) { paint() }
                        if (width == 805) {
                            check(tap(view,"예상 재생"))
                            fun player(v:View):androidx.media3.common.Player? {
                                if (v is androidx.media3.ui.PlayerView) return v.player
                                if (v is ViewGroup) for (i in 0 until v.childCount) player(v.getChildAt(i))?.let { return it }
                                return null
                            }
                            withTimeout(40_000) { while ((player(view)?.currentPosition ?: 0L) < 300L) {
                                player(view)?.volume=0f; paint()
                            } }
                            check(tap(view,"재생 닫기")); repeat(2) { paint() }
                        }
                        check(tap(view,"취소") && cancelled)
                    }
                    if (overview && checkDialog && width == 375) {
                        fun click(node: SemanticsNode, text: String): Boolean {
                            if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true &&
                                node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true) return true
                            return node.children.any { click(it, text) }
                        }
                        fun clickIn(root: View, label: String): Boolean {
                            if (root is RootForTest && click(root.semanticsOwner.rootSemanticsNode, label)) return true
                            return root is ViewGroup && (0 until root.childCount).any { clickIn(root.getChildAt(it), label) }
                        }
                        val before = model.state.value.trailer!!.editorSnapshot()
                        check(clickIn(view, "장면 기본 길이")) { "missing first-editor default button" }
                        suspend fun dialogControl(label: String) {
                            withTimeout(7_000) {
                                while (true) {
                                    frame.sendFrame(System.nanoTime()); host.measure(ws, hs); host.layout(0, 0, w, h); delay(40)
                                    if (android.view.inspector.WindowInspector.getGlobalWindowViews().any { clickIn(it, label) }) break
                                }
                            }
                        }
                        dialogControl("4초"); dialogControl("취소")
                        repeat(3) { frame.sendFrame(System.nanoTime()); delay(34) }
                        check(model.state.value.trailer!!.editorSnapshot() == before) { "cancel wrote the open draft" }
                    }
                    if(focus!=null) {
                        val chosen=session.editor?.scenes?.firstOrNull { it.key==focus }
                        val source=session.sources.firstOrNull { it.id==chosen?.sourceId }
                        fun tap(node: SemanticsNode):Boolean {
                            val cfg=node.config
                            val target=source?.name
                            if(target!=null && cfg.getOrNull(SemanticsProperties.ContentDescription)?.any { it==target }==true &&
                                cfg.getOrNull(SemanticsActions.OnClick)?.action?.invoke()==true) return true
                            for(child in node.children) if(tap(child))return true
                            return false
                        }
                        fun walk(v:View):Boolean {
                            if(v is androidx.compose.ui.platform.AbstractComposeView && v.childCount>0) return walk(v.getChildAt(0))
                            if(v is androidx.compose.ui.node.RootForTest && tap(v.semanticsOwner.rootSemanticsNode))return true
                            return v is ViewGroup && (0 until v.childCount).any{walk(v.getChildAt(it))}
                        }
                        walk(view)
                        repeat(3){frame.sendFrame(System.nanoTime());host.measure(ws,hs);host.layout(0,0,w,h);delay(24)}
                    }
                    fun grab() = android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888).also {
                        val canvas=android.graphics.Canvas(it);canvas.drawColor(android.graphics.Color.WHITE);view.draw(canvas)
                    }
                    val firstFrame = grab()
                    if (overview && !checkDialog) {
                        fun tap(node: SemanticsNode, match: (String) -> Boolean): Boolean {
                            val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                            if (desc.any(match) && node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true) return true
                            return node.children.any { tap(it,match) }
                        }
                        fun walk(v: View, match: (String) -> Boolean): Boolean {
                            if (v is RootForTest && tap(v.semanticsOwner.rootSemanticsNode, match)) return true
                            return v is ViewGroup && (0 until v.childCount).any { walk(v.getChildAt(it),match) }
                        }
                        check(walk(view) { it.startsWith("2번 장면 ") })
                        repeat(8) {frame.sendFrame(System.nanoTime());host.measure(ws,hs);host.layout(0,0,w,h);delay(32)}
                        val after = grab()
                        val selectedFile = File(root,"nasfinder-2471-selected-$width.png")
                        check(!selectedFile.exists())
                        try {selectedFile.outputStream().use {check(after.compress(Bitmap.CompressFormat.PNG,100,it))}} finally {after.recycle()}
                        if (width == 805) {
                            val before = model.state.value.trailer!!.editorSnapshot()
                            check(walk(view) { it == "이 장면 0.5초 늘리기" })
                            val changed = model.state.value.trailer!!
                            check(kotlin.math.abs(changed.totalDuration - (session.totalDuration + .5)) < .034)
                            check(changed.editor!!.scenes.zip(before.editor!!.scenes).count { it.first != it.second } == 1)
                            model.editorUndo()
                            check(model.state.value.trailer!!.editorSnapshot() == before)
                        }
                    }
                    firstFrame
                } finally {view.disposeComposition();decor.removeView(host);recomposer.cancel();runner.cancel()}
            }
            try { out.outputStream().use{check(bmp.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))} } finally {bmp.recycle()}
        }
    } finally { withContext(Dispatchers.Main){activity.finish()} }
}
