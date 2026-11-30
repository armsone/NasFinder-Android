package com.armsone.nasfinder.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import com.armsone.nasfinder.R
import java.io.File
import java.util.UUID

enum class MovieSample(val title:String,private val raw:Int,private val extension:String="wav") {
    DAILY("햇살 한 컷",R.raw.movie_daily_loop),TRAVEL("여행의 설렘",R.raw.movie_travel_joy),
    DRAMA("광고 클래식 드라마",R.raw.movie_ad_classical_drama),GOLF("골프치러 가자",R.raw.movie_golf_lets_go),
    SNOW("지우에게 첫눈이란",R.raw.movie_jiwoo_first_snow_original,"mp3"),BABY("베이비 워킹",R.raw.movie_jiwoo_first_snow);
    @Synchronized fun track(context:Context): TrailerMusicTrack {
        val root=File(context.filesDir,"movie-bundled-music").apply { mkdirs() }
        val file=File(root,"${name.lowercase()}.$extension")
        if(!file.isFile) {
            val temp=File(root,UUID.randomUUID().toString())
            try {
                context.resources.openRawResource(raw).use { input -> temp.outputStream().use(input::copyTo) }
                check(temp.renameTo(file)) { "기본 음악을 준비하지 못했습니다." }
            } finally { temp.delete() }
        }
        val reader=MediaMetadataRetriever()
        val duration=try { reader.setDataSource(file.path); reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()/1000.0 }
            finally { reader.release() }
        return TrailerMusicTrack(file,title,duration)
    }
}
enum class MoviePresetChoice(val title:String,val description:String,val clipSeconds:Double,val music:MovieSample?) {
    DAILY("일상", "2초 클립과 날짜 자막", 2.0, null),
    QUICK("퀵","1초 클립과 기본 음악",1.0,MovieSample.DAILY),
    TRAVEL("여행","1초 클립과 여행 엔딩",1.0,MovieSample.TRAVEL),
    LIFE("인생","2초 클립으로 기록",2.0,null),
    GOLF("골프","4초 클립과 스윙 중심 편집",4.0,MovieSample.GOLF)
}

/** Materialize the chosen defaults into this new draft. Subsequent edits and reopening use the
 * stored scenes, soundtrack, editable date mark and ending, independent of the home buttons. */
internal fun MoviePresetChoice.newHomeProject(sources: List<TrailerSource>, moments: List<JourneyMoment>): EditorProject? {
    if (this != MoviePresetChoice.DAILY && this != MoviePresetChoice.GOLF && this != MoviePresetChoice.TRAVEL) return null
    val plan = recommendTrailerPlan(sources, clipSeconds)?.scenes ?: return null
    val cuts = plan.map { if (it.source.isImage) it.copy(length = clipSeconds) else it }
    val project = EditorProject.fromPlan(cuts, autoPlan = false, musicVolume = .75f)
    val travel = this == MoviePresetChoice.TRAVEL
    val hiddenPhotos = if (travel) initialGroupedPhotoExclusions(sources, 6) else emptySet()
    val dateText = if (travel) {
        CaptionDateFormatter.range(if (sources.size > 1) sources.map { it.captureTimeMillis } else emptyList())
    } else CaptionDateFormatter.single()
    val caption = (if (travel) CaptionStylePreset.Travel else CaptionStylePreset.Pop)
        .applyTo(SceneCaption(dateText, column = 0, row = 0))
    return project.copy(
        defaultSceneSeconds = clipSeconds,
        scenes = project.scenes.map { scene ->
            scene.copy(excluded = scene.sourceId in hiddenPhotos)
        },
        personalMark = caption,
        outroCard = if (travel) project.outroCard.copy(enabled = true,
            travelTheme = EndingInfoCardTheme.TreasureMap, travelMoments = moments) else project.outroCard,
    )
}
