package com.armsone.nasfinder.ui

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.util.Base64
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import com.armsone.nasfinder.R
import com.google.common.collect.ImmutableList
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.*

enum class MoviePlatform(val title: String, val icon: Int) {
    HANCLIP("한클립", R.drawable.movie_logo_mark), INSTAGRAM("인스타그램", R.drawable.movie_copyright_instagram),
    FACEBOOK("페이스북", R.drawable.movie_copyright_facebook), YOUTUBE("유튜브", R.drawable.movie_copyright_youtube),
    BLOG("블로그", R.drawable.movie_copyright_blog), KAKAO("카카오톡", R.drawable.movie_copyright_kakaotalk),
    X("엑스", R.drawable.movie_copyright_x), PHONE("전화번호", R.drawable.movie_copyright_telephone),
    HOMEPAGE("홈페이지", R.drawable.movie_copyright_homepage), CUSTOM("내 이미지", R.drawable.movie_copyright_custom)
}
enum class MovieIconColor(val title: String) { ORIGINAL("원본"), GRAY("회색"), TINT("지정색") }

/** A small, self-contained PNG keeps undo, draft copies and privacy scopes independent of an external URI. */
data class MovieLogo(
    val enabled: Boolean = false,
    val platform: MoviePlatform = MoviePlatform.HANCLIP,
    val address: String = "", val showAddress: Boolean = true,
    val imagePng: String? = null,
    val column: Int = 4, val row: Int = 4,
    val size: Int = 100, val opacity: Int = 100,
    val colorMode: MovieIconColor = MovieIconColor.ORIGINAL,
    val color: Int = Color.WHITE, val shadowColor: Int = Color.BLACK, val shadowOpacity: Int = 50,
) {
    fun toJson() = JSONObject().apply {
        put("enabled", enabled); put("platform", platform.name); put("address", address); put("showAddress", showAddress)
        imagePng?.let { put("image", it) }; put("column", column); put("row", row); put("size", size); put("opacity", opacity)
        put("mode", colorMode.name); put("color", color); put("shadowColor", shadowColor); put("shadowOpacity", shadowOpacity)
    }
    companion object {
        fun fromJson(o: JSONObject) = MovieLogo(
            o.optBoolean("enabled"), MoviePlatform.entries.find { it.name == o.optString("platform") } ?: MoviePlatform.HANCLIP,
            o.optString("address"), o.optBoolean("showAddress", true), o.optString("image").takeIf { it.isNotEmpty() && it.length <= 400000 },
            o.optInt("column", 4).coerceIn(0,4), o.optInt("row", 4).coerceIn(0,4), o.optInt("size",100).coerceIn(35,260),
            o.optInt("opacity",100).coerceIn(0,100), MovieIconColor.entries.find { it.name == o.optString("mode") } ?: MovieIconColor.ORIGINAL,
            o.optInt("color",Color.WHITE), o.optInt("shadowColor",Color.BLACK), o.optInt("shadowOpacity",50).coerceIn(0,100),
        )

        fun readImage(context: Context, uri: Uri): String {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "읽을 수 있는 로고 이미지를 선택해 주세요." }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: error("로고 이미지를 열 수 없습니다.")
            val scale = min(1f, 256f / max(raw.width, raw.height))
            val bitmap = Bitmap.createScaledBitmap(raw, max(1,(raw.width * scale).roundToInt()), max(1,(raw.height * scale).roundToInt()), true)
            return try { ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
            } } finally { if (bitmap !== raw) bitmap.recycle(); raw.recycle() }
        }
    }
}

internal fun movieLogoBitmap(context: Context, mark: MovieLogo, w: Int, h: Int): Bitmap {
    val src = if (mark.platform == MoviePlatform.CUSTOM) mark.imagePng?.let { data ->
        val bytes = Base64.decode(data, Base64.DEFAULT)
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if (bounds.outWidth in 1..256 && bounds.outHeight in 1..256) BitmapFactory.decodeByteArray(bytes,0,bytes.size) else null
    } else null
    val icon = src ?: BitmapFactory.decodeResource(context.resources, mark.platform.icon)
    val result = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(result)
        val edge = min(w,h).toFloat()
        val extent = edge * .066f * mark.size / 100f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val ratio = extent / max(icon.width,icon.height)
        val iw = icon.width * ratio; val ih = icon.height * ratio
        val text = if (mark.showAddress) mark.address.trim().ifEmpty { mark.platform.title } else ""
        val effective = when(mark.colorMode) { MovieIconColor.GRAY -> Color.GRAY; else -> mark.color }
        paint.color = effective
        paint.alpha = (255 * mark.opacity / 100)
        paint.typeface = Typeface.create(Typeface.DEFAULT,Typeface.BOLD); paint.textSize = extent * .65f
        val gap = if (text.isEmpty()) 0f else extent*.25f
        val maxText = (w*.90f-iw-gap).coerceAtLeast(0f)
        val cut = paint.breakText(text,true,maxText,null)
        val label = if(cut < text.length && cut > 1) text.take(cut-1)+"…" else text.take(cut)
        val tw = paint.measureText(label)
        val width = iw+gap+tw; val height = max(ih, paint.descent()-paint.ascent())
        val pad = edge*.045f
        val left = pad + ((w-2*pad-width).coerceAtLeast(0f))*mark.column/4f
        val top = pad + ((h-2*pad-height).coerceAtLeast(0f))*mark.row/4f
        val shadow = mark.shadowColor and 0x00ffffff or ((255*mark.shadowOpacity*mark.opacity/10000) shl 24)
        if (mark.shadowOpacity>0) paint.setShadowLayer(extent*.08f,extent*.03f,extent*.04f,shadow)
        if(mark.colorMode != MovieIconColor.ORIGINAL) paint.colorFilter=PorterDuffColorFilter(effective,PorterDuff.Mode.SRC_IN)
        val iy=top+(height-ih)/2f
        canvas.drawBitmap(icon,null,RectF(left,iy,left+iw,iy+ih),paint)
        paint.colorFilter = null
        canvas.drawText(label,left+iw+gap,top+height*.5f-(paint.ascent()+paint.descent())*.5f,paint)
        return result
    } finally { icon.recycle() }
}

internal fun movieLogoEffects(context: Context, mark: MovieLogo?, w: Int, h: Int): List<OverlayEffect> {
    if (mark?.enabled != true || mark.opacity == 0) return emptyList()
    val overlay: TextureOverlay = BitmapOverlay.createStaticBitmapOverlay(movieLogoBitmap(context,mark,w,h))
    return listOf(OverlayEffect(ImmutableList.of(overlay)))
}
