// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Palette {
    val Coral = Color(0xFFFF6B57)
    val Cream = Color(0xFFFFF3E6)
    val Ink = Color(0xFF0E0E10)
    val Card = Color(0xFF1C1C20)
    val Line = Color(0x22FFFFFF)
    val Glass = Color(0x66000000)
    val Sub = Color(0xB3FFF3E6)
}

/** 모든 화면 맨 아래 제작자 표기 */
@Composable
fun ByEom(modifier: Modifier = Modifier) {
    Text("by eom", color = Palette.Cream.copy(alpha = 0.45f), fontSize = 11.sp, letterSpacing = 1.sp, modifier = modifier)
}

/** 갤러리 영상 썸네일 */
@Composable
fun VideoThumb(uri: Uri?, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(uri, Size(360, 640), null) }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A30)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else PlayIcon(Modifier.size(16.dp), Color(0x55FFFFFF))
    }
}

/** 전체 영상의 특정 시각 프레임 (장면 썸네일) */
@Composable
fun FrameThumb(uri: Uri?, timeUs: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri, timeUs) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                r.getScaledFrameAtTime(timeUs + 300_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 426)
            } catch (e: Exception) { null } finally { runCatching { r.release() } }
        }
    }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2A30)), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else PlayIcon(Modifier.size(14.dp), Color(0x55FFFFFF))
    }
}

@Composable
fun PlayIcon(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val p = Path().apply {
            moveTo(size.width * 0.2f, 0f); lineTo(size.width, size.height / 2); lineTo(size.width * 0.2f, size.height); close()
        }
        drawPath(p, color)
    }
}

@Composable
fun BackIcon(modifier: Modifier, color: Color = Palette.Cream) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val s = 2.2.dp.toPx()
        drawLine(color, Offset(w * 0.65f, h * 0.15f), Offset(w * 0.3f, h * 0.5f), s, androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, Offset(w * 0.3f, h * 0.5f), Offset(w * 0.65f, h * 0.85f), s, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

@Composable
fun GearIcon(modifier: Modifier, color: Color = Palette.Cream) {
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2); val r = size.minDimension / 2
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            drawLine(color, Offset(c.x + (r * 0.55f) * Math.cos(a).toFloat(), c.y + (r * 0.55f) * Math.sin(a).toFloat()),
                Offset(c.x + r * 0.95f * Math.cos(a).toFloat(), c.y + r * 0.95f * Math.sin(a).toFloat()), r * 0.28f)
        }
        drawCircle(color, r * 0.62f, c)
        drawCircle(Palette.Card, r * 0.28f, c)
    }
}

@Composable
fun TrashIcon(modifier: Modifier, color: Color = Palette.Sub) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val s = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.15f, h * 0.25f), Offset(w * 0.85f, h * 0.25f), s)
        drawLine(color, Offset(w * 0.4f, h * 0.12f), Offset(w * 0.6f, h * 0.12f), s)
        val p = Path().apply { moveTo(w * 0.25f, h * 0.3f); lineTo(w * 0.32f, h * 0.9f); lineTo(w * 0.68f, h * 0.9f); lineTo(w * 0.75f, h * 0.3f) }
        drawPath(p, color, style = androidx.compose.ui.graphics.drawscope.Stroke(s))
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** "20261217_150512" → "2026. 12. 17." */
fun formatStampDate(stamp: String): String =
    if (stamp.length >= 8) "${stamp.substring(0, 4)}. ${stamp.substring(4, 6).toInt()}. ${stamp.substring(6, 8).toInt()}." else ""

/** "20261217_150512" → "오후 3:05" */
fun formatStampTime(stamp: String): String {
    if (stamp.length < 13) return ""
    val h = stamp.substring(9, 11).toInt(); val m = stamp.substring(11, 13)
    val ampm = if (h < 12) "오전" else "오후"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$ampm $h12:$m"
}
