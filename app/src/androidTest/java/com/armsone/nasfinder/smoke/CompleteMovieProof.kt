package com.armsone.nasfinder.smoke

import android.app.Instrumentation
import android.graphics.*
import android.media.MediaMetadataRetriever
import androidx.core.content.FileProvider
import com.armsone.nasfinder.NasFinderApplication
import com.armsone.nasfinder.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID
import kotlin.math.abs

internal fun highlightPaceProof(directory: File): String {
    // Only metadata is needed to exercise the real planner. No image, project or media file is opened.
    val sources = (1..155).map { id ->
        TrailerSource(id, "사진 $id", File(directory, "synthetic-$id.jpg"), 0.0, 960, 540,
            AudioAnalysisResult(emptyList(), 0.0), null, isImage = true)
    }
    val scenes = sources.map { EditorScene(it.id.toLong(), it.id, 0.0, 1620.0 / 155) }
    val session = TrailerSession(directory = directory, sources = sources, editor = EditorProject(scenes))
    fun plan(input: TrailerSession) =
        checkNotNull(planDraftDuration(input, 30.0))
    val all = plan(session)
    check(abs(session.totalDuration - 1620.0) < .001)
    check(all.includedCount == 155 && abs(all.actual - 30.0) < .034)
    val protected = scenes.first().copy(length = 4.0, automationProtected = true)
    val excluded = scenes.last().copy(excluded = true, manual = ManualFields.NONE.with(ManualField.EXCLUSION))
    val protectedSession = session.copy(editor = EditorProject(listOf(protected) + scenes.drop(1).dropLast(1) + excluded))
    val guarded = plan(protectedSession)
    val result = checkNotNull(guarded.result.editor)
    check(guarded.includedCount == 154 && abs(guarded.actual - 30.0) < .034)
    check(result.scene(excluded.key) == excluded)
    val shortClips = session.copy(sources = sources.map { it.copy(isImage = false, duration = 1.0) },
        editor = EditorProject(scenes.map { it.copy(length = 1.0) }))
    val short = plan(shortClips)
    check(short.includedCount == 155 && abs(short.actual - 30.0) < .034)
    return "PASS 155 included scenes fitted to 30s. Manual exclusion retained; old timing flags do not change the target."
}

internal fun Bitmap.logoPixels():Int {
    var count=0
    for(y in 0 until height/3) for(x in 0 until width/3) {
        val c=getPixel(x,y)
        if(Color.red(c)>145 && Color.blue(c)>130 && Color.green(c)<90) count++
    }
    return count
}

internal suspend fun completedMovieProof(inst:Instrumentation, resumeExport:Boolean = false, exactTime:Boolean = false):String {
    val app=inst.targetContext.applicationContext as NasFinderApplication
    val external=checkNotNull(app.getExternalFilesDir(null))
    val staged=File(external,"nasfinder-245-source.mp4")
    check(staged.isFile)
    val dir=File(app.cacheDir,"shares/movie-245-${UUID.randomUUID()}").apply { check(mkdirs()) }
    val movie=staged.copyTo(File(dir,"첫 장면.mp4"))
    val photo=File(dir,"두 번째 장면.jpg")
    val logo=File(dir,"내 투명 로고.png")
    fun asset(file:File,w:Int,h:Int,mode:Bitmap.CompressFormat,draw:(Bitmap)->Unit) {
        val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {draw(image);file.outputStream().use {check(image.compress(mode,100,it))} } finally {image.recycle()}
    }
    asset(photo,640,360,Bitmap.CompressFormat.JPEG){it.eraseColor(Color.rgb(24,41,43))}
    photo.writeBytes(MotionPhotoCodec.create(photo.readBytes(),staged.readBytes()))
    asset(logo,200,120,Bitmap.CompressFormat.PNG){
        Canvas(it).drawOval(14f,8f,186f,112f,Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.MAGENTA})
    }
    fun uri(file:File)=FileProvider.getUriForFile(app,"${app.packageName}.sharefiles",file)
    val origins=setOf("local:${uri(movie)}","local:${uri(photo)}")
    val mark=MovieLogo(enabled=true,platform=MoviePlatform.CUSTOM,address="내 영화",imagePng=MovieLogo.readImage(app,uri(logo)),
        column=0,row=0,size=170,opacity=90)
    var id:String?=null
    val results=mutableSetOf<UUID>()
    val model=withContext(Dispatchers.Main){NasFinderViewModel(app)}
    suspend fun saved()=withTimeout(60_000){model.state.first{ s->
        check(s.trailer?.error==null){s.trailer?.error.orEmpty()}
        s.trailer?.prepared==true && s.trailer?.saveState==EditorSaveState.SAVED
    }.trailer!!}
    suspend fun <T> change(block:()->T):TrailerSession {withContext(Dispatchers.Main){block()};return saved()}
    fun checkedFile(name:String)=File(external,"nasfinder-245-$name").also{check(!it.exists())}
    try {
        val initial=change {model.startLocalMediaTrailer(listOf(uri(movie),uri(photo)))}
        id=checkNotNull(initial.draftId)
        check(initial.editor!!.logoMark==null && initial.sources.size==2)
        if (!resumeExport) {
        val moved=withContext(Dispatchers.Main){model.editorChooseAllMotionPictures(true)}
        check(moved==1 && saved().sources.all { !it.isImage })
        val restored=withContext(Dispatchers.Main){model.editorChooseAllMotionPictures(false)}
        check(restored==1 && saved().sources.count { it.isImage }==1)
        check(change{model.editorUndo()}.sources.all { !it.isImage })
        check(change{model.editorRedo()}.sources.count { it.isImage }==1)
        val beforeBatch=saved()
        val full=change{check(model.editorSetVideoBatch(VideoBatchMode.FULL))}
        check(full.editor!!.scenes.any { it.priorSelectedLength!=null })
        val resumedRanges=change{check(model.editorSetVideoBatch(VideoBatchMode.SELECTED))}
        check(resumedRanges.editor!!.scenes==beforeBatch.editor!!.scenes)
        val travelDesigns=EndingInfoCardTheme.entries.map { theme ->
            val stops=listOf(JourneyMoment(0,1_650_000_000_000L,37.54,126.98,"서울"),JourneyMoment(1,1_650_086_400_000L,35.18,129.08,"부산"))
            val image=EndingInfoCardRenderer.render(app,TrailerTitleCard(enabled=true,travelTheme=theme,travelMoments=stops),null,320,180,null)
            try {val pixels=IntArray(320*180);image.getPixels(pixels,0,320,0,0,320,180);pixels.contentHashCode()} finally{image.recycle()}
        }
        check(travelDesigns.distinct().size==5)
        } else {
            withContext(Dispatchers.Main){model.editorChooseAllMotionPictures(false)}
            saved()
        }
        if(exactTime) {
            val prepared=saved()
            val still=prepared.editor!!.scenes.first{ it.sourceId == prepared.sources.first { source -> source.isImage }.id }
            val video=prepared.editor!!.scenes.first{ it.sourceId == prepared.sources.first { source -> !source.isImage }.id }
            val atTwo=change { model.editorSetExactSceneDuration(still.key,2.0) }
            val before=atTwo.totalDuration
            val atTen=change { model.editorSetExactSceneDuration(still.key,10.0) }
            check(atTen.editor!!.scene(still.key)!!.length==10.0 && abs(atTen.totalDuration-before-8.0)<.05)
            check(atTen.editor!!.scene(video.key)!!.let { s -> atTwo.editor!!.scene(video.key)!!.let { s.start == it.start && s.length == it.length } })
            withContext(Dispatchers.Main){model.suspendTrailerDraft();model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(id!!)))}
            val latest=saved()
            check(latest.editor!!.scene(still.key)!!.length==10.0)
            captureDraftTiming(inst,app,model,latest,external, focus=still.key)
            withContext(Dispatchers.Main){model.exportEditorProject(saveToPhoneHard=true)}
            val savedOutput=withTimeout(150_000){model.state.first{s->
                check(s.trailer?.error==null && s.trailer?.export?.error==null){s.trailer?.error ?: s.trailer?.export?.error.orEmpty()}
                s.trailer?.saved==true && s.trailer?.outputRevision==s.trailer?.revision
            }}
            val recordId=UUID.fromString(File(latest.directory,"phonehard-save.receipt").readLines()[1])
            results+=recordId
            val out=savedOutput.inboxFiles.single{it.id==recordId}.file
            out.copyTo(checkedFile("exact.mp4"))
            val decoder=MediaMetadataRetriever()
            val duration=try { decoder.setDataSource(out.path);decoder.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() } finally{decoder.release()}
            check(abs(duration/1000.0-latest.totalDuration)<.075)
            withContext(Dispatchers.Main){model.stageGalleryMovies(listOf(uri(photo)))}
            check(model.state.value.pendingCollectionImport==null)
            withContext(Dispatchers.Main){model.stageGalleryMovies(listOf(uri(movie)))}
            check(model.state.value.pendingCollectionImport?.entries?.singleOrNull()?.uri == uri(movie).toString())
            withContext(Dispatchers.Main){model.cancelCollectionImport()}
            return "PASS exact scene duration 2.0 → 10.0 in one edit, other source window retained; reopened total ${latest.totalDuration}s, exported ${duration}ms. Finished-library entry rejects a photo and stages only selected movie."
        }
        val withCard=change{ model.editorSetOutroCard(TrailerTitleCard(enabled=true,title="END",duration=1.0,usesFirstOrLastImage=false)) }
        val video=withCard.editor!!.scenes.first{it.sourceId==withCard.sources.first{src->!src.isImage}.id}
        val still=withCard.editor!!.scenes.first{it.sourceId==withCard.sources.first{src->src.isImage}.id}
        val withGoal=change{model.editorSetDraftDuration(4.0)}
        check(abs(withGoal.totalDuration-4.0)<.05){"Whole target 4.0 produced ${withGoal.totalDuration}"}
        val protected=withGoal
        val adjust=change{ model.editorTrimScene(still.key,0.0,protected.editor!!.scene(still.key)!!.length+.5) }
        check(abs(adjust.totalDuration-withGoal.totalDuration-.5)<.06)
        val fixed=change{ model.editorSetDraftDuration(12.0) }
        check(abs(fixed.totalDuration-12.0)<.04)
        val text=SceneCaption("연습 작품",column=4,row=4,size=CaptionSize.SMALL)
        change{model.editorSetMovieMarks(fixed.movieEditOwner(),text,mark)}
        withContext(Dispatchers.Main){model.suspendTrailerDraft();model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(id!!)))}
        val reopened=saved()
        check(reopened.editor!!.logoMark==mark && abs(reopened.totalDuration-fixed.totalDuration)<.04)
        captureDraftTiming(inst,app,model,reopened,external)
        val live=previewMark(app,reopened,checkedFile("preview.png"),logoWitness=true)
        suspend fun export(name:String,visible:Boolean):Long {
            withContext(Dispatchers.Main){model.exportEditorProject(saveToPhoneHard=true)}
            val success=withTimeout(150_000){model.state.first {s->
                val t=s.trailer
                check(t?.error==null && t?.export?.error==null){t?.error ?: t?.export?.error.orEmpty()}
                t?.saved==true && t.outputRevision==t.revision
            }}
            val recordId=UUID.fromString(File(success.trailer!!.directory,"phonehard-save.receipt").readLines()[1]); results+=recordId
            val record=success.inboxFiles.single { it.id==recordId }
            withContext(Dispatchers.Main){model.previewInboxFile(record)}
            withTimeout(15_000){model.state.first{it.imagePreview?.cachedFile==record.file}}
            withContext(Dispatchers.Main){model.closeImagePreview()}
            val file=checkedFile(name); record.file.copyTo(file)
            val reader=MediaMetadataRetriever()
            try {
                reader.setDataSource(file.path)
                val ms=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                check(abs(ms/1000.0-reopened.totalDuration)<.075) { "MP4 $ms differs from timeline ${reopened.totalDuration}" }
                for (t in listOf(500_000L,(ms-400)*1000)) {
                    val bmp=checkNotNull(reader.getScaledFrameAtTime(t,MediaMetadataRetriever.OPTION_CLOSEST,640,360))
                    val pixels=try{bmp.logoPixels()}finally{bmp.recycle()}
                    check(if(visible) pixels>25 else pixels==0){"mark=$visible at $t saw $pixels magenta pixels"}
                }
                return ms
            } finally{reader.release()}
        }
        val timed=export("marked.mp4",true)
        change{model.editorSetMovieMarks(reopened.movieEditOwner(),null,mark.copy(enabled=false))}
        val plain=export("plain.mp4",false)
        check(movie.readBytes().contentEquals(staged.readBytes()))
        return "PASS motion-photo batch video/still + undo/redo, full range + selected restoration, five distinct journey themes; two sources whole 4.0s → individual +0.5s → protected and edited clips survive impossible 12s target → reopened timeline ${reopened.totalDuration}s. Custom transparent PNG retained, 90% at upper left, live preview $live magenta pixels, marked MP4 ${timed}ms with ending logo, off MP4 ${plain}ms with 0 logo pixels."
    } finally {
        val owned=TrailerDraftStore.getAllDrafts().firstOrNull{d->d.id==id || (d.sources.isNotEmpty() && d.sources.all{it.originKey in origins})}
        if(owned!=null) {
            File(owned.directory,"phonehard-save.receipt").takeIf(File::isFile)?.readLines()?.getOrNull(1)?.let { results+=UUID.fromString(it) }
            withContext(Dispatchers.Main){ if(model.state.value.trailer?.draftId==owned.id)model.suspendTrailerDraft() }
            results.forEach{if(app.inbox.allRecords().any { record -> record.id == it }) check(app.inbox.delete(it))}
            check(TrailerDraftStore.removeDraft(owned))
        }
        check(dir.deleteRecursively())
    }
}

internal suspend fun finishedLibraryProof(inst: Instrumentation): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val staged = File(app.getExternalFilesDir(null), "nasfinder-245-source.mp4")
    check(staged.isFile)
    val token = UUID.randomUUID()
    val dir = File(app.cacheDir, "shares/finished-library-$token").apply { check(mkdirs()) }
    val movie = staged.copyTo(File(dir, "library-$token.mp4"))
    val image = File(dir, "not-a-movie.jpg").apply { writeBytes(byteArrayOf(1, 2)) }
    fun uri(file: File) = FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", file)
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    try {
        // A previous version sent this proof's synthetic video to PhoneHard. Remove only its verified bytes and time.
        val from = java.time.Instant.parse("2026-11-30T06:54:10Z")
        val until = java.time.Instant.parse("2026-11-30T06:54:50Z")
        app.inbox.allRecords().filter { it.originalFilename == "첫 장면.mp4" && it.importedAt >= from && it.importedAt <= until &&
            it.byteCount == staged.length() && app.inbox.file(it).readBytes().contentEquals(staged.readBytes())
        }.forEach { check(app.inbox.delete(it.id)) }
        withContext(Dispatchers.Main) {
            model.stageGalleryMovies(listOf(uri(image)))
            check(model.state.value.screen == Screen.FinishedMovies && model.state.value.pendingCollectionImport == null)
            model.stageGalleryMovies(listOf(uri(movie)))
            check(model.state.value.pendingCollectionImport?.entries?.singleOrNull()?.uri == uri(movie).toString())
            model.cancelCollectionImport()
            check(model.state.value.pendingCollectionImport == null)
            model.stageGalleryMovies(listOf(uri(movie)))
            model.confirmCollectionImport(asReference = false)
        }
        val item = withTimeout(30_000) { model.state.first { it.collections.any { target -> target.sourceUri == uri(movie).toString() } } }
            .collections.single { it.sourceUri == uri(movie).toString() }
        check(item.inFinishedLibrary && File(item.localFilePath).readBytes().contentEquals(movie.readBytes()))
        val posters = extractPosterCandidates(app, item.localFilePath, count = 6, phase = 0)
        check(posters.isNotEmpty())
        val oldPoster = item.posterFilePath
        withContext(Dispatchers.Main) { model.confirmCollectionPoster(item.id,posters.last()) }
        withTimeout(20_000) { model.state.first { it.collections.any { row -> row.id == item.id && row.posterFilePath != oldPoster } } }
        posters.forEach(Bitmap::recycle)
        withContext(Dispatchers.Main) {
            model.renameCollectionVideo(item.id,"달력 영화 $token","합성 메모")
            model.toggleCollectionPin(item.id)
            model.show(Screen.FinishedMovies)
            model.refreshCollections()
        }
        val reopened = model.state.value.collections.single { it.id == item.id }
        check(reopened.isPinned && reopened.memo == "합성 메모" && File(reopened.posterFilePath!!).isFile)
        withContext(Dispatchers.Main) { model.previewCollectionVideo(reopened) }
        withTimeout(15_000) { model.state.first { it.imagePreview?.cachedFile?.absolutePath == reopened.localFilePath } }
        withContext(Dispatchers.Main) { model.closeImagePreview() }
        check(movie.readBytes().contentEquals(staged.readBytes()))
        return "PASS finished movie gallery rejects photo, stages movie, cancel, explicitly import copy, poster selection, memo/pin, reopen playback and original bytes preserved."
    } finally {
        DurableCollectionStore.getAllItems().filter { it.sourceUri == uri(movie).toString() }.forEach { check(DurableCollectionStore.removeVideo(it.id)) }
        check(dir.deleteRecursively())
    }
}

internal suspend fun singlePhotoMinuteProof(inst: Instrumentation, travelExport: Boolean = false, durationDx: Boolean = false, largeOnly: Boolean = false, overview: Boolean = false, overviewScreenOnly: Boolean = false): String {
    val app = inst.targetContext.applicationContext as NasFinderApplication
    val root = File(app.cacheDir, "shares/photo-minute-${UUID.randomUUID()}").apply { check(mkdirs()) }
    val picture = File(root,"합성 사진.jpg")
    val bitmap = Bitmap.createBitmap(960,540,Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f,540f,960f,0f,Color.rgb(31,90,91),Color.rgb(235,201,146),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,960f,540f,paint)
        paint.shader = null
        paint.color = Color.rgb(251,221,157)
        canvas.drawCircle(670f,172f,77f,paint)
        paint.color = Color.rgb(23,72,68)
        canvas.drawPath(Path().apply { moveTo(0f,432f);lineTo(294f,208f);lineTo(640f,540f);lineTo(0f,540f);close() },paint)
        picture.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,91,it)) }
    } finally { bitmap.recycle() }
    val uri = FileProvider.getUriForFile(app,"${app.packageName}.sharefiles",picture)
    val model = withContext(Dispatchers.Main) { NasFinderViewModel(app) }
    val origin = "local:$uri"
    var draftId: String? = null
    var recordId: UUID? = null
    suspend fun saved() = withTimeout(45_000) { model.state.first { s ->
        check(s.trailer?.error == null) { s.trailer?.error.orEmpty() }
        s.trailer?.prepared == true && s.trailer?.saveState == EditorSaveState.SAVED
    }.trailer!! }
    try {
        if (largeOnly) {
            val source=TrailerSource(1,"합성 사진",picture,0.0,960,540,AudioAnalysisResult(emptyList(),0.0),null,isImage=true)
            val sample=TrailerSession(directory=root,sources=listOf(source),total=4.0,busy=false,prepared=true,
                editor=EditorProject(listOf(EditorScene(1,1,0.0,4.0))))
            captureDraftTiming(inst,app,model,sample,checkNotNull(app.getExternalFilesDir(null)),largeOnly=true)
            return "PASS actual Android time pane, 320×350dp available content and 2× type. Both editable minute/second fields were reached, 12 seconds entered, final Apply target scrolled fully into view (at least 44dp high). Controlled reduced viewport; system IME not shown."
        }
        val selected = if (overview) {
            listOf(uri) + (2..4).map { index ->
                val file = File(root, "풍경 $index.jpg")
                val image = BitmapFactory.decodeFile(picture.path).copy(Bitmap.Config.ARGB_8888, true)
                try {
                    val canvas = Canvas(image)
                    val palette = when(index) {
                        2 -> intArrayOf(0xffb6dce2.toInt(),0xffebe5c2.toInt(),0xff387c81.toInt(),0xffdfb878.toInt())
                        3 -> intArrayOf(0xffd7c4c8.toInt(),0xfff4d4a6.toInt(),0xff865e65.toInt(),0xffc08777.toInt())
                        else -> intArrayOf(0xffafc0ad.toInt(),0xffe7dfbe.toInt(),0xff3e7061.toInt(),0xff79936b.toInt())
                    }
                    val p=Paint(Paint.ANTI_ALIAS_FLAG)
                    p.shader=LinearGradient(0f,0f,0f,540f,palette[0],palette[1],Shader.TileMode.CLAMP)
                    canvas.drawRect(0f,0f,960f,540f,p); p.shader=null
                    p.color=0xfff9dda5.toInt(); canvas.drawCircle(190f*index,110f,60f,p)
                    p.color=palette[3]
                    canvas.drawPath(Path().apply { moveTo(0f,360f);quadTo(220f*index,120f,960f,350f);lineTo(960f,540f);lineTo(0f,540f);close() },p)
                    p.color=palette[2]
                    canvas.drawPath(Path().apply { moveTo(0f,400f);quadTo(780f-index*80f,210f+index*25f,960f,370f);lineTo(960f,540f);lineTo(0f,540f);close() },p)
                    file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 91, it)) }
                } finally { image.recycle() }
                FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", file)
            }
        } else if (durationDx) {
            val extra = (2..6).map { index ->
                val image = BitmapFactory.decodeFile(picture.path).copy(Bitmap.Config.ARGB_8888, true)
                val file = File(root,"풍경 ${index}.jpg")
                try {
                    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textSize=95f }
                    Canvas(image).drawText("장면 $index",65f,120f,paint)
                    file.outputStream().use{check(image.compress(Bitmap.CompressFormat.JPEG,92,it))}
                } finally {image.recycle()}
                FileProvider.getUriForFile(app,"${app.packageName}.sharefiles",file)
            }
            val video=File(app.getExternalFilesDir(null),"nasfinder-247-dx-synthetic.mp4").copyTo(File(root,"스윙 연습.mp4"))
            listOf(uri) + extra + FileProvider.getUriForFile(app,"${app.packageName}.sharefiles",video)
        } else if (travelExport) {
            val duplicate = picture.copyTo(File(root, "같은 풍경.jpg"))
            listOf(uri, FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", duplicate))
        } else listOf(uri)
        withContext(Dispatchers.Main) {
            if (durationDx || overview) model.chooseMoviePreset(MoviePresetChoice.DAILY,fromHome=true)
            if (travelExport) model.chooseMoviePreset(MoviePresetChoice.TRAVEL, fromHome = true)
            model.startLocalMediaTrailer(selected)
        }
        val first = saved()
        draftId = checkNotNull(first.draftId)
        if (overview) {
            fun equalsTime(a: Double, b: Double) = check(abs(a-b) < .034) { "$a != $b" }
            val initial = checkNotNull(first.editor)
            equalsTime(first.totalDuration, 8.0); check(initial.defaultSceneSeconds == 2.0)
            captureDraftTiming(inst, app, model, first, checkNotNull(app.getExternalFilesDir(null)), overview = true, checkDialog = !overviewScreenOnly)
            if (overviewScreenOnly) {
                val voice = TrailerVoiceoverTake(relativeFile = "voiceovers/synthetic.m4a", outputStart = 4.4, sourceOut = .7)
                val anchored = initial.copy(introCard = initial.introCard.copy(enabled = true, duration = 2.0), voiceovers = listOf(voice))
                val expanded = checkNotNull(first.copy(editor = anchored).clipDefaultChange(5.0)).project
                val beforeVoice = anchored.canonicalClipMappings(includeCards = true)
                val afterVoice = expanded.canonicalClipMappings(includeCards = true)
                check(beforeVoice.take(3) == afterVoice.take(3) && expanded.voiceovers == listOf(voice))
                check(expanded.scenes.map { it.length } == listOf(2.0, 2.0, 5.0, 5.0))
                return "PASS four first-editor renders, 375 and 805dp before and after selecting scene 2; inline +0.5 edited only that scene, undo restored data. Absolute narration over scene 2 (after a 2s title) and the preceding scene stayed aligned when later defaults changed."
            }
            val keys = initial.scenes.map { it.key }
            withContext(Dispatchers.Main) {
                model.editorTrimScene(keys[1], 0.0, 2.0)
                model.editorSetSceneExcluded(setOf(keys[3]), true)
            }
            val prior = saved()
            val snapshot = prior.editorSnapshot()
            val trial = checkNotNull(prior.clipDefaultChange(4.0))
            check(trial.editable == 2 && trial.kept == 1)
            equalsTime(trial.project.totalDuration, 10.0)
            check(model.state.value.trailer!!.editorSnapshot() == snapshot)
            withContext(Dispatchers.Main) { check(model.applyProjectClipDefault(prior.movieEditOwner(), prior.revision, 4.0)) }
            val basic = saved(); equalsTime(basic.totalDuration, 10.0)
            val target = checkNotNull(planDraftDuration(basic, 14.0))
            withContext(Dispatchers.Main) { check(model.applyDraftDuration(target)) }
            val whole = saved(); equalsTime(whole.totalDuration, 14.0)
            check(whole.editor!!.defaultSceneSeconds == 4.0)
            withContext(Dispatchers.Main) {
                check(!model.applySingleSceneTime(whole.movieEditOwner(), whole.revision, keys[3], 9.0))
                check(model.applySingleSceneTime(whole.movieEditOwner(), whole.revision, keys.first(), 3.0))
            }
            val single = saved(); equalsTime(single.totalDuration, 14.0 - whole.editor!!.scene(keys.first())!!.length + 3.0)
            check(single.editor!!.scene(keys.first())!!.manual.timing)
            withContext(Dispatchers.Main) { check(model.applyProjectClipDefault(single.movieEditOwner(), single.revision, 5.0)) }
            val again = saved(); equalsTime(again.totalDuration, 8.0 + single.editor!!.scene(keys[1])!!.length)
            val extra = picture.copyTo(File(root, "새 풍경.jpg"))
            val added = EditorAddCandidate.LocalUri(FileProvider.getUriForFile(app, "${app.packageName}.sharefiles", extra), extra.name, false)
            withContext(Dispatchers.Main) { model.editorAddCandidates(listOf(added)) }
            val extended = withTimeout(45_000) { model.state.first { it.trailer?.sources?.size == 5 && it.trailer?.saveState == EditorSaveState.SAVED }.trailer!! }
            equalsTime(extended.totalDuration, again.totalDuration + 5.0)
            check(extended.editor!!.scenes.single { it.sourceId == extended.sources.last().id }.length == 5.0)
            withContext(Dispatchers.Main) { model.suspendTrailerDraft(); model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(checkNotNull(draftId)))) }
            val opened = saved()
            equalsTime(opened.totalDuration, 15.0)
            check(opened.editor!!.defaultSceneSeconds == 5.0 && opened.editor.scene(keys.first())!!.length == 3.0)
            check(opened.editor.scene(keys[3])!!.excluded && opened.editor.scene(keys[1])!!.manual.timing)
            check(opened.musicPolicy == first.musicPolicy && opened.musicTrack == first.musicTrack)
            return "PASS Native first editor, four selected photos. Initially 8s / default 2s; protect one and exclude one; default 4s => 10s; movie target 14s stays default 4s; one clip 3s => 11s. Excluded clip ignored. Default 5s => 10s with manual 3s and protected 2s kept; new photo 5s => 15s. Reopened with original music policy, scene selection, protection and default intact."
        }
        if (durationDx) {
            val project=checkNotNull(first.editor)
            val photos=project.scenes.filter{ scene -> first.sources.single { it.id==scene.sourceId }.isImage }
            val swing=project.scenes.single { scene -> first.sources.none { it.id==scene.sourceId && it.isImage } }
            val wav=File(root,"연습 한 곡.wav")
            val hz=22050; val samples=(hz*6.5).toInt()
            val buffer=java.nio.ByteBuffer.allocate(44+2*samples).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray()); buffer.putInt(36+samples*2); buffer.put("WAVEfmt ".toByteArray());buffer.putInt(16)
            buffer.putShort(1);buffer.putShort(1);buffer.putInt(hz); buffer.putInt(hz*2);buffer.putShort(2);buffer.putShort(16)
            buffer.put("data".toByteArray());buffer.putInt(samples*2)
            repeat(samples) { buffer.putShort((100*kotlin.math.sin(2.0*kotlin.math.PI*440*it/hz)).toInt().toShort()) }
            wav.writeBytes(buffer.array())
            val song=TrailerMusicTrack(wav,"연습 한 곡",6.5)
            withContext(Dispatchers.Main) {
                model.editorTrimScene(swing.key,swing.start,swing.length)
                model.editorApplySceneCaption(setOf(photos[1].key),SceneCaption("직접 쓴 자막"))
                model.editorSetExactSceneDuration(photos[2].key,1.25)
                model.editorSetSceneExcluded(setOf(photos.last().key),true)
                model.editorSetMusic(song, TrailerMusicPolicy.LOOP_MUSIC, 2)
            }
            val baseline=saved()
            val snap=baseline.editorSnapshot()
            val noOp=checkNotNull(planDraftDuration(baseline,baseline.totalDuration))
            check(!noOp.changed && !model.applyDraftDuration(noOp))
            val keep=checkNotNull(planDraftDuration(baseline,6.5))
            val pick=keep
            check(keep.includedCount==keep.previousCount)
            check(abs(pick.actual-6.5)<.034) { "expected fit: ${pick.actual}" }
            val floor=checkNotNull(planDraftDuration(baseline,1.0))
            check(abs(floor.actual-1.0) < .034)
            val discard=checkNotNull(planDraftDuration(baseline,6.5,song.copy(name="다른 음악")))
            check(discard.changed && model.state.value.trailer?.editorSnapshot()==snap)
            captureDraftTiming(inst, app, model, baseline, checkNotNull(app.getExternalFilesDir(null)),durationPanel=true)
            check(model.state.value.trailer?.editorSnapshot()==snap && model.state.value.trailer?.revision==baseline.revision)
            withContext(Dispatchers.Main){check(model.applyDraftDuration(pick))}
            val adopted=saved()
            check(adopted.editorSnapshot()==pick.result && adopted.musicPolicy==baseline.musicPolicy && adopted.musicFitCount==baseline.musicFitCount)
            check(adopted.editor!!.scene(photos.last().key)==baseline.editor!!.scene(photos.last().key))
            val bringBack=checkNotNull(planDraftDuration(adopted,baseline.totalDuration))
            val recovered=checkNotNull(bringBack.result.editor)
            check(bringBack.includedCount==keep.previousCount && recovered.budgetReserve.isEmpty())
            check(recovered.scenes.map { it.key } == baseline.editor!!.scenes.map { it.key })
            check(recovered.scene(photos.last().key)?.excluded==true && recovered.scene(photos.last().key)?.budgetExcluded==false)
            withContext(Dispatchers.Main){model.editorUndo()}
            val undone=saved()
            check(undone.editorSnapshot()==snap && !model.applyDraftDuration(pick))
            withContext(Dispatchers.Main){model.editorRedo()}
            val restored=saved()
            check(restored.editorSnapshot()==pick.result)
            withContext(Dispatchers.Main){model.suspendTrailerDraft();model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(checkNotNull(draftId))))}
            val opened=saved()
            check(opened.editorSnapshot()==restored.editorSnapshot())
            withContext(Dispatchers.Main){model.exportEditorProject(saveToPhoneHard=true)}
            val exported=withTimeout(90_000){model.state.first { st ->
                check(st.trailer?.error==null && st.trailer?.export?.error==null){st.trailer?.error ?: st.trailer?.export?.error.orEmpty()}
                st.trailer?.saved==true
            }}
            recordId=UUID.fromString(File(opened.directory,"phonehard-save.receipt").readLines()[1])
            val record=exported.inboxFiles.single { it.id==recordId }
            withContext(Dispatchers.Main){model.previewInboxFile(record)}
            withTimeout(10_000){model.state.first{ it.imagePreview?.cachedFile==record.file }}
            withContext(Dispatchers.Main){model.closeImagePreview()}
            record.file.copyTo(File(app.getExternalFilesDir(null),"nasfinder-247-dx-result.mp4"))
            return "PASS actual home preset, 7 selected sources, current ${baseline.totalDuration}s, one song 6.5s; all ${keep.includedCount}, highlights ${pick.includedCount} with all scenes eligible. Lowest feasible ${floor.actual}s. Current-target/cancel/alternative song unchanged; on-device trial CompositionPlayer advanced; adopt/undo/redo/reopen identical snapshots. Explicit exclusion unchanged. Phone-hard export saved & opened."
        }
        if (travelExport) {
            val project = checkNotNull(first.editor)
            check(project.scenes.count { !it.excluded } == 1 && project.scenes.count { it.excluded } == 1)
            check(project.outroCard.enabled && project.outroCard.travelTheme == EndingInfoCardTheme.TreasureMap)
            check(first.musicTrack?.name == "여행의 설렘" && abs(first.totalDuration - 4.0) < .001)
            withContext(Dispatchers.Main) { model.exportEditorProject(saveToPhoneHard = true) }
            val completed = withTimeout(90_000) { model.state.first { state ->
                val session = state.trailer
                check(session?.error == null && session?.export?.error == null) { session?.error ?: session?.export?.error.orEmpty() }
                session?.saved == true && session.outputRevision == session.revision
            } }
            recordId = UUID.fromString(File(first.directory, "phonehard-save.receipt").readLines()[1])
            val record = completed.inboxFiles.single { it.id == recordId }
            withContext(Dispatchers.Main) { model.previewInboxFile(record) }
            val preview = withTimeout(10_000) { model.state.first { it.imagePreview?.cachedFile == record.file }.imagePreview!! }
            check(preview.kind == BuiltInPreviewKind.VIDEO)
            val played = withContext(Dispatchers.Main) {
                val player = androidx.media3.exoplayer.ExoPlayer.Builder(app).build()
                try {
                    player.volume = 0f
                    player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(preview.cachedFile)))
                    player.prepare(); player.play()
                    withTimeout(15_000) { while (player.playbackState != androidx.media3.common.Player.STATE_ENDED) {
                        player.playerError?.let { throw it }; delay(100)
                    } }
                    player.currentPosition
                } finally { player.release(); model.closeImagePreview() }
            }
            val proof = File(app.getExternalFilesDir(null), "nasfinder-2461-travel-proof.mp4")
            record.file.copyTo(proof)
            return "PASS travel home preset, two matching photographs, one included 1s, 3s TreasureMap, 여행의 설렘. Saved to phone hard and reopened with its video preview; ExoPlayer played to ENDED at ${played}ms."
        }
        check(first.sources.single().isImage && first.totalDuration < 30.0)
        val key = first.editor!!.scenes.single().key
        withContext(Dispatchers.Main) { model.editorSetDraftDuration(60.0) }
        val allocated = saved()
        check(abs(allocated.totalDuration-60.0) < .034) { "whole target produced ${allocated.totalDuration}" }
        withContext(Dispatchers.Main) { model.editorSetExactSceneDuration(key,2.0) }
        check(abs(saved().totalDuration-2.0) < .034)
        withContext(Dispatchers.Main) { model.editorSetExactSceneDuration(key,60.0) }
        val exact = saved()
        check(exact.editor!!.scene(key)!!.length == 60.0 && abs(exact.totalDuration-60.0) < .034)
        withContext(Dispatchers.Main) {
            model.suspendTrailerDraft()
            model.resumeTrailerDraft(checkNotNull(TrailerDraftStore.draft(checkNotNull(draftId))))
        }
        val reopened = saved()
        check(reopened.editor!!.scene(key)!!.length == 60.0 && abs(reopened.totalDuration-60.0)<.034)
        withContext(Dispatchers.Main) { model.exportEditorProject(saveToPhoneHard=true) }
        val finished = withTimeout(240_000) { model.state.first { s ->
            check(s.trailer?.error==null && s.trailer?.export?.error==null) { s.trailer?.error ?: s.trailer?.export?.error.orEmpty() }
            s.trailer?.saved == true && s.trailer?.outputRevision == s.trailer?.revision
        } }
        recordId = UUID.fromString(File(reopened.directory,"phonehard-save.receipt").readLines()[1])
        val file = finished.inboxFiles.single { it.id == recordId }.file
        val media = android.media.MediaExtractor()
        val videoMicros = try {
            media.setDataSource(file.absolutePath)
            val index = (0 until media.trackCount).first { i -> media.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) == "video/avc" }
            val format = media.getTrackFormat(index)
            val duration = format.getLong(android.media.MediaFormat.KEY_DURATION)
            check(abs(duration-60_000_000) < 35_000) { "H264 track ${duration}us" }
            media.selectTrack(index)
            media.seekTo(59_000_000,android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            while (media.sampleTime >= 0 && media.sampleTime < 59_000_000) media.advance()
            check(media.sampleTime >= 59_000_000)
            duration
        } finally { media.release() }
        file.copyTo(File(app.getExternalFilesDir(null),"nasfinder-245-photo-minute.mp4"))
        return "PASS one JPEG. Initial recommendation ${first.totalDuration}s, whole target ${allocated.totalDuration}s, single clip exact 2s → 60s, reopened ${reopened.totalDuration}s. H264 video track ${videoMicros}us; sample beyond 59s verified."
    } finally {
        val owned = TrailerDraftStore.getAllDrafts().singleOrNull { it.id == draftId || it.sources.singleOrNull()?.originKey == origin }
        if (owned != null) {
            val receiptId = File(owned.directory,"phonehard-save.receipt").takeIf { it.isFile }?.readLines()?.getOrNull(1)?.let(UUID::fromString)
            withContext(Dispatchers.Main) { if (model.state.value.trailer?.draftId == owned.id) model.suspendTrailerDraft() }
            listOfNotNull(recordId,receiptId).distinct().forEach { if (app.inbox.allRecords().any { row -> row.id == it }) check(app.inbox.delete(it)) }
            check(TrailerDraftStore.removeDraft(owned))
        }
        check(root.deleteRecursively())
    }
}
