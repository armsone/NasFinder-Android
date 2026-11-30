package com.armsone.nasfinder.ui

import android.graphics.Color as NativeColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun PersonalMarkDialog(
    current: SceneCaption?, currentLogo: MovieLogo?, sources: List<TrailerSource>,
    isCurrent: () -> Boolean, onDismiss: () -> Unit, onSave: (SceneCaption?, MovieLogo?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logo by remember { mutableStateOf(currentLogo ?: MovieLogo()) }
    var caption by remember { mutableStateOf(current ?: SceneCaption("", size = CaptionSize.SMALL, column = 4, row = 4)) }
    var showText by rememberSaveable { mutableStateOf(current != null) }
    var editingLogo by rememberSaveable { mutableStateOf(current == null || currentLogo?.enabled == true) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && isCurrent()) scope.launch {
            loading = true
            try {
                val data = withContext(Dispatchers.IO) { MovieLogo.readImage(context,uri) }
                if (!isCurrent()) return@launch
                logo = logo.copy(enabled=true, platform=MoviePlatform.CUSTOM, imagePng=data)
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (e: Exception) { message = e.localizedMessage ?: "이미지를 읽지 못했습니다." }
            finally { loading = false }
        }
    }
    val textValue = caption.takeIf { showText }?.normalizedOrNull()
    val words = remember(textValue) { textValue?.let { SceneCaptionRenderer.render(context,it,480,270) } }
    val icon = remember(logo) { if(logo.enabled) movieLogoBitmap(context,logo,480,270) else null }
    val cols=listOf("왼쪽","왼쪽 안쪽","가운데","오른쪽 안쪽","오른쪽")
    val rows=listOf("위","위쪽 안쪽","가운데","아래쪽 안쪽","아래")
    AlertDialog(onDismissRequest=onDismiss, title={Text("문구·로고")}, text={
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).background(Color(0xFF253F40))) {
                icon?.let { Image(it.asImageBitmap(),"로고 위치",Modifier.fillMaxSize()) }
                words?.let { Image(it.asImageBitmap(),"문구 위치",Modifier.fillMaxSize()) }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!editingLogo,{editingLogo=false},{ Text("표시 문구") })
                FilterChip(editingLogo,{editingLogo=true},{ Text("로고·주소") })
            }
            if(editingLogo) {
                MarkSwitch("영상에 로고 표시",logo.enabled) { logo=logo.copy(enabled=it) }
                if(logo.enabled) {
                    MarkPosition("플랫폼",MoviePlatform.entries.map{it.title},logo.platform.ordinal) { logo=logo.copy(platform=MoviePlatform.entries[it]) }
                    if(logo.platform==MoviePlatform.CUSTOM) {
                        OutlinedButton({ if (isCurrent()) picker.launch(arrayOf("image/*")) }, enabled=!loading) { Text(if(loading) "이미지 읽는 중…" else if(logo.imagePng==null) "로고 이미지 선택" else "로고 이미지 변경") }
                    }
                    MarkSwitch("이름·주소 함께 표시",logo.showAddress) { logo=logo.copy(showAddress=it) }
                    if(logo.showAddress) OutlinedTextField(logo.address,{logo=logo.copy(address=it.take(256))},label={Text("이름 또는 주소")},placeholder={Text(logo.platform.title)},singleLine=true)
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        MarkPosition("가로",cols,logo.column,Modifier.weight(1f)){logo=logo.copy(column=it)}
                        MarkPosition("세로",rows,logo.row,Modifier.weight(1f)){logo=logo.copy(row=it)}
                    }
                    MarkSlider("크기",logo.size,35..260){logo=logo.copy(size=it)}
                    MarkSlider("불투명도",logo.opacity,0..100){logo=logo.copy(opacity=it)}
                    MarkPosition("아이콘 색", MovieIconColor.entries.map{it.title},logo.colorMode.ordinal){logo=logo.copy(colorMode=MovieIconColor.entries[it])}
                    MarkColor("표시 색",logo.color){logo=logo.copy(color=it)}
                    MarkColor("그림자 색",logo.shadowColor){logo=logo.copy(shadowColor=it)}
                    MarkSlider("그림자 불투명도",logo.shadowOpacity,0..100){logo=logo.copy(shadowOpacity=it)}
                }
            } else {
                MarkSwitch("본편과 시작 카드에 문구 표시",showText) { showText=it }
                if(showText) {
                    OutlinedTextField(caption.text,{caption=caption.copy(text=it)},label={Text("표시할 문구")},maxLines=3)
                    val dates=sources.map { it.captureTimeMillis }.filter { it>0 }.sorted()
                    if(dates.isNotEmpty()) TextButton({
                        val format=SimpleDateFormat("yyyy. M. d.",Locale.KOREAN)
                        val from=format.format(Date(dates.first())); val to=format.format(Date(dates.last()))
                        val range=if(from==to) from else "$from – $to"
                        caption=caption.copy(text=listOf(caption.text.trim(),range).filter(String::isNotEmpty).joinToString("\n"))
                    }) { Text("촬영 기간 넣기") }
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        MarkPosition("가로",cols,caption.column,Modifier.weight(1f)){caption=caption.copy(column=it)}
                        MarkPosition("세로",rows,caption.row,Modifier.weight(1f)){caption=caption.copy(row=it)}
                    }
                    MarkPosition("크기",CaptionSize.entries.map{it.title},caption.size.ordinal){caption=caption.copy(size=CaptionSize.entries[it])}
                    val fonts=remember { CaptionFont.entries.map { it.fontId } + CaptionFontStore.list(context).map { it.id } }
                    MarkPosition("글꼴",fonts,fonts.indexOf(caption.effectiveFontName).coerceAtLeast(0)){caption=caption.withFont(fonts[it])}
                    MarkColor("글자 색",caption.textColor){caption=caption.copy(textColor=it)}
                    MarkSwitch("그림자",caption.shadowEnabled){caption=caption.copy(shadowEnabled=it)}
                    if(caption.shadowEnabled) {
                        MarkColor("그림자 색",caption.shadowColor){caption=caption.copy(shadowColor=it)}
                        MarkSlider("그림자 불투명도",(caption.shadowOpacity*100).roundToInt(),0..100){caption=caption.copy(shadowOpacity=it/100f)}
                    }
                    MarkSlider("줄 간격",(caption.lineSpacing*100).roundToInt(),50..200){caption=caption.copy(lineSpacing=it/100f)}
                }
            }
            message?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        }
    },confirmButton={TextButton({if (isCurrent()) onSave(textValue,logo.takeIf { it != MovieLogo() }) else onDismiss()},enabled=!loading && (!showText || textValue!=null)){Text("적용")}},
        dismissButton={TextButton(onDismiss){Text("취소")}})
}

@Composable
private fun MarkSwitch(label:String, enabled:Boolean, update:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(enabled,update)}
}
@Composable
private fun MarkSlider(label:String, value:Int, range:IntRange, update:(Int)->Unit) {
    Text("$label · ${value}%",style=MaterialTheme.typography.labelMedium)
    Slider(value.toFloat(),{update(it.roundToInt())},valueRange=range.first.toFloat()..range.last.toFloat())
}
@Composable
private fun MarkColor(label:String, color:Int, update:(Int)->Unit) {
    var entry by remember(color) { mutableStateOf("#%06X".format(color and 0xFFFFFF)) }
    OutlinedTextField(entry,{ input ->
        entry=input.take(7)
        if (entry.matches(Regex("#[0-9a-fA-F]{6}"))) update(NativeColor.parseColor(entry))
    },label={Text(label)}, singleLine=true, leadingIcon={ Box(Modifier.size(16.dp).background(Color(color))) })
}

@Composable
private fun MarkPosition(label:String, choices:List<String>, at:Int, modifier:Modifier=Modifier, choose:(Int)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton({open=true},contentPadding=PaddingValues(horizontal=8.dp)){Text("$label · ${choices[at]}")}
        DropdownMenu(open,{open=false}){choices.forEachIndexed { i,title -> DropdownMenuItem(text={Text(title)},onClick={choose(i);open=false}) }}
    }
}
