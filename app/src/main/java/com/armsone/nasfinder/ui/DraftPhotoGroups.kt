package com.armsone.nasfinder.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class GroupPhoto(val source:TrailerSource,val measure:PhotoSelectionMetrics,val ratio:Double)
private fun findMoviePhotoGroups(sources:List<TrailerSource>):List<List<GroupPhoto>> {
    val result=mutableListOf<MutableList<GroupPhoto>>()
    sources.filter { it.isImage }.forEach { source ->
        val bmp=source.thumbnail?.takeUnless { it.isRecycled } ?: return@forEach
        val photo=GroupPhoto(source,measurePhotoSelectionBitmap(bmp),source.width.toDouble()/source.height.coerceAtLeast(1))
        val group=result.asReversed().take(8).find { group ->
            val previous=group.last()
            photoSelectionCloseness(photo.measure,photo.ratio,previous.measure,previous.ratio)!=null
        }
        if(group==null) result+=mutableListOf(photo) else group+=photo
    }
    return result.filter { it.size>1 }
}

/** Choose the highest-rated ceil(count / interval) photos from each visually similar group.
 * Every original stays in the project so the owner can turn individual photos back on. */
internal fun initialGroupedPhotoExclusions(sources: List<TrailerSource>, interval: Int): Set<Int> =
    findMoviePhotoGroups(sources).flatMap { group ->
        val count = (group.size + interval - 1) / interval
        group.sortedByDescending { it.measure.sharpness * .6 + it.measure.exposure * .4 }
            .drop(count).map { it.source.id }
    }.toSet()

@Composable
internal fun DraftPhotoGroups(session:TrailerSession,model:NasFinderViewModel) {
    var open by remember { mutableStateOf(false) }
    TextButton({open=true}){Text("비슷한 묶음사진 고르기")}
    if(!open) return
    val sessionKey=session.sources
    var groups by remember(sessionKey) { mutableStateOf<List<List<GroupPhoto>>?>(null) }
    LaunchedEffect(sessionKey) { groups=withContext(Dispatchers.Default){ findMoviePhotoGroups(sessionKey) } }
    AlertDialog(onDismissRequest={open=false},title={Text("묶음사진")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(groups==null) Text("사진 비교 중…") else if(groups!!.isEmpty()) Text("함께 묶을 비슷한 사진이 없습니다.")
            if(!groups.isNullOrEmpty()) {
                var interval by remember(session.editor?.photoGroupInterval) { mutableIntStateOf(session.editor?.photoGroupInterval ?: 6) }
                Text("묶음마다 ${interval}장 중 대표 1장",style=MaterialTheme.typography.labelLarge)
                Slider(interval.toFloat(),{interval=it.toInt().coerceIn(1,20)},valueRange=1f..20f,steps=18)
                TextButton({
                    val allKeys=mutableSetOf<Long>(); val selected=mutableSetOf<Long>()
                    val scenes=session.editor?.scenes.orEmpty()
                    groups.orEmpty().forEach { group -> group.chunked(interval).forEach { block ->
                        val sourceIds=block.map{it.source.id}.toSet()
                        val batch=scenes.filter { it.sourceId in sourceIds }
                        allKeys+=batch.map{it.key}
                        val locked=batch.filter{it.manual!=ManualFields.NONE}
                        val retained=locked.filterNot{it.excluded}
                        selected+=retained.map{it.key}
                        if(retained.isEmpty()) {
                            val available=batch.filterNot{it in locked}.map{it.sourceId}.toSet()
                            val best=block.filter{it.source.id in available}.maxByOrNull{it.measure.sharpness*.6+it.measure.exposure*.4}
                            if(best!=null) selected+=batch.filter{it.sourceId==best.source.id && it !in locked}.map{it.key}
                        }
                    } }
                    if(selected.isNotEmpty()) model.editorChoosePhotoGroup(allKeys,selected,automatic=true,interval=interval)
                }) { Text("이 간격으로 모든 묶음에 적용") }
            }
            groups.orEmpty().forEachIndexed { index,group ->
                val sourceIds=group.map { it.source.id }.toSet()
                val scenes=session.editor?.scenes.orEmpty().filter { it.sourceId in sourceIds }
                val keys=scenes.map{it.key}.toSet()
                val current=scenes.filterNot{it.excluded}.map{it.key}.toSet()
                if(keys.isNotEmpty()) {
                    Text("${index+1}번째 묶음 · ${group.size}장", style=MaterialTheme.typography.titleSmall)
                    group.forEach { photo ->
                        val items=scenes.filter { it.sourceId==photo.source.id }.map { it.key }.toSet()
                        if(items.isNotEmpty()) Row(verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(items.any { it in current },{selected->
                                val keep=if(selected) current+items else current-items
                                if(keep.isNotEmpty())model.editorChoosePhotoGroup(keys,keep)
                            })
                            photo.source.thumbnail?.let { Image(it.asImageBitmap(),null,Modifier.size(44.dp),contentScale=ContentScale.Crop) }
                            Text(photo.source.name, maxLines=1,modifier=Modifier.weight(1f).padding(start=6.dp))
                        }
                    }
                    Row { TextButton({
                        val locked=scenes.filter { it.manual != ManualFields.NONE }
                        val available=scenes.filterNot { it in locked }.map { it.sourceId }.toSet()
                        val keep=locked.filterNot { it.excluded }.map { it.key }.toMutableSet()
                        if(keep.isEmpty()) {
                            val best=group.filter{it.source.id in available}.maxByOrNull{it.measure.sharpness*.6+it.measure.exposure*.4}
                            if(best!=null) keep+=scenes.filter{it.sourceId==best.source.id && it !in locked}.map{it.key}
                        }
                        if(keep.isNotEmpty())model.editorChoosePhotoGroup(keys,keep,automatic=true)
                    }){Text("자동으로 대표 선택")}; TextButton({model.editorChoosePhotoGroup(keys,keys)}){Text("전체 사용")} }
                }
            }
        }
    },confirmButton={TextButton({open=false}){Text("닫기")}})
}
