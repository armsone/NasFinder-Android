package com.armsone.nasfinder.ui

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale

enum class EndingInfoCardTheme(val title:String) { Caption("자막"),TreasureMap("보물지도"),Itinerary("여행 일정"),Landmark("랜드마크"),Office("오피스") }

data class JourneyMoment(val sourceId:Int,val sourceCreatedAtMillis:Long?,val sourceLatitude:Double?,val sourceLongitude:Double?,val sourceLocationName:String?) {
    fun toJson() = JSONObject().apply {
        put("source",sourceId); sourceCreatedAtMillis?.let{put("date",it)}; sourceLatitude?.let{put("lat",it)}
        sourceLongitude?.let{put("lon",it)}; sourceLocationName?.let{put("name",it)}
    }
    companion object {
        fun fromJson(o:JSONObject) = JourneyMoment(o.getInt("source"),o.optLong("date").takeIf{it>0},
            o.optDouble("lat").takeIf{it.isFinite()},o.optDouble("lon").takeIf{it.isFinite()},o.optString("name").ifBlank{null})
        fun of(source:TrailerSource): JourneyMoment {
            val coordinate=runCatching {
                if(source.isImage) ExifInterface(source.file.absolutePath).latLong
                else {
                    val reader=MediaMetadataRetriever()
                    try {
                        reader.setDataSource(source.file.absolutePath)
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { value ->
                            Regex("([+-][0-9.]+)([+-][0-9.]+)").find(value)?.let { match -> doubleArrayOf(match.groupValues[1].toDouble(),match.groupValues[2].toDouble()) }
                        }
                    } finally { reader.release() }
                }
            }.getOrNull()
            val label=coordinate?.let{ String.format(Locale.US,"%.2f°, %.2f°",it[0],it[1]) }
            return JourneyMoment(source.id,source.captureTimeMillis.takeIf{it>0},coordinate?.get(0),coordinate?.get(1),label)
        }
    }
}

internal data class JourneyStyle(val endingInfoCardTheme:EndingInfoCardTheme,val endingInfoCardVariation:Int,val caption:SceneCaption) {
    val fontName get()=caption.effectiveFontName
    val textColorHex get()="#%06X".format(caption.textColor and 0xFFFFFF)
    val shadowEnabled get()=caption.shadowEnabled
    val shadowOpacity get()=caption.shadowOpacity.toDouble()
    val shadowColorHex get()="#%06X".format(caption.shadowColor and 0xFFFFFF)
}

@Composable
internal fun TravelEndingControls(card:TrailerTitleCard,sources:List<TrailerSource>,isCurrent:()->Boolean,onChange:(TrailerTitleCard)->Unit) {
    var open by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val updated by rememberUpdatedState(card)
    val changed by rememberUpdatedState(onChange)
    fun choose(theme:EndingInfoCardTheme?) {
        open=false
        if (!isCurrent()) return
        if(theme==null) { changed(updated.copy(travelTheme=null,travelMoments=emptyList()));return }
        scope.launch {
            preparing=true
            try {
                val known=updated.travelMoments.associateBy { it.sourceId }
                val moments=withContext(Dispatchers.IO) { sources.distinctBy { it.id }.map { known[it.id] ?: JourneyMoment.of(it) } }
                if (!isCurrent()) return@launch
                changed(updated.copy(travelTheme=theme,travelVariation=updated.travelVariation+1,travelMoments=moments))
            } finally {preparing=false}
        }
    }
    Box {
        OutlinedButton({open=true},enabled=!preparing){Text(if(preparing)"촬영 정보 읽는 중…" else "엔딩 디자인 · ${card.travelTheme?.title ?: "제목·부제"}")}
        DropdownMenu(open,{open=false}){
            DropdownMenuItem({Text("제목·부제")},{choose(null)})
            EndingInfoCardTheme.entries.forEach { theme -> DropdownMenuItem({Text(theme.title)},{choose(theme)}) }
        }
    }
    if(card.travelTheme!=null) {
        TextButton({choose(card.travelTheme)},enabled=!preparing){Text("현재 장면 순서로 다시 구성")}
        JourneyPlaces(card,sources,isCurrent,onChange)
    }
}

@Composable
private fun JourneyPlaces(card:TrailerTitleCard,sources:List<TrailerSource>,isCurrent:()->Boolean,onChange:(TrailerTitleCard)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    var open by remember {mutableStateOf(false)}
    var selectedId by remember {mutableStateOf<Int?>(null)}
    val latest by rememberUpdatedState(card)
    val commit by rememberUpdatedState(onChange)
    if(card.travelMoments.isEmpty())return
    TextButton({open=true}){Text("장소 이름 편집")}
    if(!open)return
    val chosen=card.travelMoments.firstOrNull{it.sourceId==selectedId}
    if(chosen==null) {
        AlertDialog(onDismissRequest={open=false},title={Text("장소를 넣을 장면")},text={
            Column(Modifier.verticalScroll(rememberScrollState())) {
                card.travelMoments.forEach { moment ->
                    TextButton({selectedId=moment.sourceId}) {
                        Text(sources.firstOrNull{it.id==moment.sourceId}?.name ?: "장면 ${moment.sourceId}")
                    }
                }
            }
        },confirmButton={TextButton({open=false}){Text("닫기")}})
    } else key(chosen.sourceId) {
        var text by remember {mutableStateOf(chosen.sourceLocationName.orEmpty())}
        var message by remember {mutableStateOf<String?>(null)}
        var search by remember {mutableStateOf<Job?>(null)}
        val scope=rememberCoroutineScope()
        fun leave(){search?.cancel();selectedId=null}
        AlertDialog(onDismissRequest={leave()},title={Text("장소 이름")},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text,{search?.cancel();search=null;text=it.take(120)},label={Text("도시 또는 장소")},singleLine=true)
                val lat=chosen.sourceLatitude;val lon=chosen.sourceLongitude
                if(lat!=null && lon!=null) {
                    Text("‘장소명 찾기’를 누르면 이 장면의 좌표를 Android 위치 서비스로 보냅니다.",style=MaterialTheme.typography.bodySmall)
                    if(search?.isActive==true) TextButton({search?.cancel();search=null}){Text("검색 취소")}
                    else OutlinedButton({
                        message=null
                        search=scope.launch {
                            try {
                                if (!isCurrent()) return@launch
                                val name=withTimeoutOrNull(10_000) { lookupJourneyPlace(context,lat,lon) }
                                ensureActive()
                                if (!isCurrent()) return@launch
                                if(name.isNullOrBlank()) message="장소를 찾지 못했습니다. 직접 입력할 수 있습니다." else text=name
                            } catch(c:CancellationException){throw c}
                            catch(_:Exception){message="장소 서비스를 사용할 수 없습니다. 직접 입력할 수 있습니다."}
                            finally {search=null}
                        }
                    }){Text("장소명 찾기")}
                }
                message?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
            }
        },confirmButton={ TextButton({
            val current=latest
            if (isCurrent()) commit(current.copy(travelMoments=current.travelMoments.map { if(it.sourceId==chosen.sourceId) it.copy(sourceLocationName=text.trim().ifBlank{null}) else it }))
            leave()
        },enabled=search?.isActive!=true){Text("적용")} },dismissButton={TextButton({leave()}){Text("취소")}})
    }
}

private suspend fun lookupJourneyPlace(context:android.content.Context,lat:Double,lon:Double):String? {
    if(!android.location.Geocoder.isPresent() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    val geocoder=android.location.Geocoder(context,Locale.KOREAN)
    val addresses:List<android.location.Address> = if(android.os.Build.VERSION.SDK_INT>=33) {
        suspendCancellableCoroutine { continuation ->
            geocoder.getFromLocation(lat,lon,1,object:android.location.Geocoder.GeocodeListener {
                override fun onGeocode(addresses:MutableList<android.location.Address>) {
                    if(continuation.isActive)continuation.resumeWith(Result.success(addresses))
                }
                override fun onError(errorMessage:String?){if(continuation.isActive)continuation.resumeWith(Result.success(emptyList()))}
            })
        }
    } else {
        @Suppress("DEPRECATION")
        withContext(Dispatchers.IO){geocoder.getFromLocation(lat,lon,1).orEmpty()}
    }
    return addresses.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea ?: it.countryName }
}
