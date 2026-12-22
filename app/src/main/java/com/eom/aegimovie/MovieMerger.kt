// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.transformer.DefaultEncoderFactory
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 1) 새 장면에 날짜를 새기고 1080x1920으로 맞춘다 (새 장면만 한 번 인코딩).
 * 2) 기존 영상 + 새 장면을 이어 붙인다. 형식이 같으면 다시 인코딩하지 않고 그대로 붙여
 *    예전 장면 화질이 떨어지지 않게 한다. 형식이 다르면(폰 교체 등) 그때만 전체를 다시 인코딩.
 */
object MovieMerger {

    /** 날짜 글씨가 그려진 투명한 1080x1920 그림. 화면 전체 크기라 배치 계산이 필요 없다. */
    fun dateBitmap(text: String): Bitmap {
        val bmp = Bitmap.createBitmap(VideoSpec.OUT_W, VideoSpec.OUT_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = VideoSpec.DATE_TEXT_PX
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, 0x99000000.toInt())
        }
        val fm = paint.fontMetrics
        val textW = paint.measureText(text)
        val padX = 26f
        val padY = 14f
        val boxH = (fm.descent - fm.ascent) + padY * 2
        val left = VideoSpec.DATE_LEFT
        val bottom = VideoSpec.OUT_H - VideoSpec.DATE_BOTTOM
        val box = RectF(left, bottom - boxH, left + textW + padX * 2, bottom)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x59000000 }
        c.drawRoundRect(box, boxH / 2, boxH / 2, bg)
        c.drawText(text, box.left + padX, box.top + padY - fm.ascent, paint)
        return bmp
    }

    private fun transformer(context: Context): Transformer =
        Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(VideoSpec.VIDEO_BITRATE).build()
                    )
                    .build()
            )
            .build()

    private fun fit(): Effect =
        Presentation.createForWidthAndHeight(VideoSpec.OUT_W, VideoSpec.OUT_H, Presentation.LAYOUT_SCALE_TO_FIT)

    /** 새 장면: 크기 맞춤 + 날짜 새기기. */
    suspend fun stampSegment(
        context: Context, input: File, dateText: String, output: File, onProgress: (Int) -> Unit,
    ) {
        val overlay = BitmapOverlay.createStaticBitmapOverlay(dateBitmap(dateText))
        val effects = Effects(
            emptyList(),
            listOf(fit(), OverlayEffect(ImmutableList.of<TextureOverlay>(overlay))),
        )
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input))).setEffects(effects).build()
        val composition = Composition.Builder(listOf(EditedMediaItemSequence(listOf(item))))
            .experimentalSetForceAudioTrack(true) // 마이크가 없어도 무음 트랙을 넣어 이어 붙이기 형식을 맞춘다
            .build()
        export(context, composition, output, onProgress)
    }

    /** 형식이 달라 그대로 붙일 수 없을 때: 전부 다시 인코딩해서 붙인다. */
    suspend fun transcodeConcat(context: Context, inputs: List<Uri>, output: File, onProgress: (Int) -> Unit) {
        val items = inputs.map { uri ->
            EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), listOf(fit())))
                .build()
        }
        val composition = Composition.Builder(listOf(EditedMediaItemSequence(items)))
            .experimentalSetForceAudioTrack(true)
            .build()
        export(context, composition, output, onProgress)
    }

    private suspend fun export(
        context: Context, composition: Composition, output: File, onProgress: (Int) -> Unit,
    ) = withContext(Dispatchers.Main) {
        output.delete()
        val t = transformer(context)
        coroutineScope {
            val poller = launch {
                val holder = ProgressHolder()
                while (true) {
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress)
                    delay(300)
                }
            }
            try {
                suspendCancellableCoroutine { cont ->
                    t.addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition, exportResult: ExportResult, exportException: ExportException,
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    cont.invokeOnCancellation { t.cancel() }
                    t.start(composition, output.absolutePath)
                }
            } finally {
                poller.cancel()
            }
        }
    }

    // ---------------- 무손실 이어 붙이기 (다시 인코딩 없음) ----------------

    private class Tracks(val ex: MediaExtractor, val video: Int, val audio: Int) {
        val vFmt: MediaFormat get() = ex.getTrackFormat(video)
        val aFmt: MediaFormat? get() = if (audio >= 0) ex.getTrackFormat(audio) else null
    }

    private fun open(context: Context, uri: Uri): Tracks {
        val ex = MediaExtractor()
        ex.setDataSource(context, uri, null)
        var v = -1
        var a = -1
        for (i in 0 until ex.trackCount) {
            val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (v < 0 && mime.startsWith("video/")) v = i
            if (a < 0 && mime.startsWith("audio/")) a = i
        }
        require(v >= 0) { "영상 트랙이 없어요" }
        return Tracks(ex, v, a)
    }

    private fun MediaFormat.int(key: String) = if (containsKey(key)) getInteger(key) else -1
    private fun MediaFormat.buf(key: String): ByteBuffer? = if (containsKey(key)) getByteBuffer(key) else null

    private fun sameVideo(a: MediaFormat, b: MediaFormat) =
        a.getString(MediaFormat.KEY_MIME) == b.getString(MediaFormat.KEY_MIME) &&
            a.int(MediaFormat.KEY_WIDTH) == b.int(MediaFormat.KEY_WIDTH) &&
            a.int(MediaFormat.KEY_HEIGHT) == b.int(MediaFormat.KEY_HEIGHT) &&
            maxOf(0, a.int(MediaFormat.KEY_ROTATION)) == maxOf(0, b.int(MediaFormat.KEY_ROTATION)) &&
            a.buf("csd-0") == b.buf("csd-0") && a.buf("csd-1") == b.buf("csd-1")

    private fun sameAudio(a: MediaFormat?, b: MediaFormat?) =
        a != null && b != null &&
            a.getString(MediaFormat.KEY_MIME) == b.getString(MediaFormat.KEY_MIME) &&
            a.int(MediaFormat.KEY_SAMPLE_RATE) == b.int(MediaFormat.KEY_SAMPLE_RATE) &&
            a.int(MediaFormat.KEY_CHANNEL_COUNT) == b.int(MediaFormat.KEY_CHANNEL_COUNT) &&
            a.buf("csd-0") == b.buf("csd-0")

    /** 모든 입력의 형식이 같으면 그대로 이어 붙이고 true. 다르면 아무것도 쓰지 않고 false. */
    fun remuxConcat(context: Context, inputs: List<Uri>, output: File): Boolean {
        val tracks = inputs.map { open(context, it) }
        try {
            val first = tracks.first()
            if (!tracks.all { sameVideo(first.vFmt, it.vFmt) && sameAudio(first.aFmt, it.aFmt) }) return false

            output.delete()
            val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var ok = false
            try {
                val rot = maxOf(0, first.vFmt.int(MediaFormat.KEY_ROTATION))
                if (rot != 0) muxer.setOrientationHint(rot)
                val outV = muxer.addTrack(first.vFmt)
                val outA = muxer.addTrack(first.aFmt!!)
                muxer.start()

                val maxSize = tracks.maxOf {
                    maxOf(it.vFmt.int(MediaFormat.KEY_MAX_INPUT_SIZE), it.aFmt!!.int(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                val buffer = ByteBuffer.allocateDirect(maxOf(maxSize, 4 * 1024 * 1024))
                val info = MediaCodec.BufferInfo()
                var offsetUs = 0L

                for (t in tracks) {
                    t.ex.selectTrack(t.video)
                    t.ex.selectTrack(t.audio)
                    var lastEnd = 0L
                    while (true) {
                        buffer.clear()
                        val size = t.ex.readSampleData(buffer, 0)
                        if (size < 0) break
                        val pts = t.ex.sampleTime
                        val outTrack = if (t.ex.sampleTrackIndex == t.video) outV else outA
                        info.set(
                            0, size, offsetUs + pts,
                            if (t.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
                        )
                        muxer.writeSampleData(outTrack, buffer, info)
                        lastEnd = maxOf(lastEnd, pts)
                        t.ex.advance()
                    }
                    // 다음 장면은 이 장면의 마지막 프레임 바로 뒤(1/30초)부터
                    offsetUs += lastEnd + 33_334L
                }
                ok = true
            } finally {
                try { muxer.stop() } catch (_: Exception) { ok = false }
                muxer.release()
                if (!ok) output.delete()
            }
            return ok
        } finally {
            tracks.forEach { it.ex.release() }
        }
    }
}
