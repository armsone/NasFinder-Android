package com.armsone.nasfinder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class VideoBatchMode(val title:String) {
    FULL("모든 영상 원본 전체"),SELECTED("모든 영상 선택 구간 복원"),SINGLE("각 영상 한 컷"),MULTIPLE("각 영상 여러 구간")
}

/** Keeps deliberate edits, separately excluded clips and reserved material while rewriting automatic groups. */
internal fun applyVideoBatch(project:EditorProject,sources:List<TrailerSource>,clipLength:Double,mode:VideoBatchMode):EditorProject? {
    val replacements=mutableMapOf<Long,List<EditorScene>>()
    var next=project.nextKey
    for(source in sources.filterNot { it.isImage }) {
        if(project.budgetReserve.any{it.sourceId==source.id})continue
        val related=project.scenes.filter{it.sourceId==source.id}
        if(mode!=VideoBatchMode.SELECTED && related.any{it.manual!=ManualFields.NONE})continue
        val active=related.filter{!it.excluded || it.hiddenForFullRange}
        val first=active.firstOrNull() ?: continue
        when(mode) {
            VideoBatchMode.FULL -> if(first.priorSelectedLength==null && source.duration>0) {
                replacements[first.key]=listOf(first.copy(start=0.0,length=source.duration,priorSelectedStart=first.start,priorSelectedLength=first.length))
                for(scene in active.drop(1)) replacements[scene.key]=listOf(scene.copy(excluded=true,hiddenForFullRange=true))
            }
            VideoBatchMode.SELECTED -> for(scene in active) {
                if(scene.manual!=ManualFields.NONE)continue
                when {
                    scene.hiddenForFullRange -> replacements[scene.key]=listOf(scene.copy(excluded=false,hiddenForFullRange=false))
                    scene.priorSelectedLength!=null -> replacements[scene.key]=listOf(scene.copy(start=scene.priorSelectedStart ?: scene.start,
                        length=scene.priorSelectedLength,priorSelectedStart=null,priorSelectedLength=null))
                }
            }
            VideoBatchMode.SINGLE,VideoBatchMode.MULTIPLE -> {
                if(first.priorSelectedLength!=null)continue
                val found=recommendTrailerPlan(listOf(source),explicitClip=clipLength)?.scenes.orEmpty()
                val windows=if(mode==VideoBatchMode.SINGLE) found.take(1) else found
                if(windows.isEmpty())continue
                val clips=windows.mapIndexed { i,window ->
                    val key=active.getOrNull(i)?.key ?: next++
                    first.copy(key=key,start=window.start,length=window.length,actionStart=window.actionStart,actionEnd=window.actionEnd)
                }
                replacements[first.key]=clips
                for(scene in active.drop(1))replacements[scene.key]=emptyList()
            }
        }
    }
    val scenes=project.scenes.flatMap { replacements[it.key] ?: listOf(it) }
    return if(scenes==project.scenes)null else project.copy(scenes=scenes,nextKey=next,autoPlan=false)
}

@Composable
internal fun DraftMovieBatchMenu(session:TrailerSession,model:NasFinderViewModel) {
    var open by remember {mutableStateOf(false)}
    var running by remember {mutableStateOf(false)}
    var notice by remember {mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    Box {
        TextButton({open=true},enabled=!running && !session.busy){Text(if(running)"모션 사진 준비 중…" else "일괄 조절")}
        DropdownMenu(open,{open=false}) {
            if(session.sources.any{!it.isImage}) VideoBatchMode.entries.forEach { mode ->
                DropdownMenuItem({Text(mode.title)},{open=false
                    if(!model.editorSetVideoBatch(mode)) notice="변경할 구간이 없습니다. 직접 편집한 장면은 유지됩니다."
                })
            }
            if(session.sources.any{TrailerMotionChoice.originalUri(it)!=null}) listOf(false to "모션 사진 모두 대표 사진으로",true to "모션 사진 모두 동영상으로").forEach { (video,title) ->
                DropdownMenuItem({Text(title)},{open=false;scope.launch {
                    running=true
                    try {
                        val n=model.editorChooseAllMotionPictures(video)
                        notice=if(n>0) "${n}개 원본 쌍에 적용했습니다." else "바꿀 수 있는 원본 쌍이 없습니다. 이미 고른 형태와 직접 편집한 장면은 유지됩니다."
                    } catch(cancelled:CancellationException){throw cancelled}
                    catch(e:Exception){notice=e.localizedMessage ?: "모션 사진을 읽지 못했습니다."}
                    finally {running=false}
                }})
            }
        }
    }
    if(notice!=null) AlertDialog(onDismissRequest={notice=null},text={Text(notice!!)},confirmButton={TextButton({notice=null}){Text("확인")}})
}
