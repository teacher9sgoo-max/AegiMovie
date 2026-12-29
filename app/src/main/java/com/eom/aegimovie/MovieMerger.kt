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
import android.util.Log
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
        context: Context, input: File, dateText: String?, output: File, onProgress: (Int) -> Unit,
    ) {
        // 날짜 새기기를 끈 경우에도 크기 맞춤은 해야 장면끼리 무손실로 이어 붙일 수 있다
        val video: List<Effect> = if (dateText == null) listOf(fit()) else listOf(
            fit(),
            OverlayEffect(ImmutableList.of<TextureOverlay>(BitmapOverlay.createStaticBitmapOverlay(dateBitmap(dateText)))),
        )
        val effects = Effects(emptyList(), video)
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

    // ---------------- 무손실 조립 (다시 인코딩 없음) ----------------
    //
    // 전체 영상은 '장면 구간'들을 이어 붙여 만든다. 장면마다 첫 프레임이 키프레임이라
    // 장면 단위로 잘라내고 붙여도 다시 인코딩할 필요가 없다(화질 그대로).
    // 장면 목록(JSON)은 영상 안의 작은 메타데이터 트랙에 함께 넣어, 앱을 다시 깔아도 장면 구분이 남는다.

    const val SCENES_MIME = "application/x-aegimovie-scenes"

    /** 잘라 붙일 구간: [startUs, endUs) */
    data class Part(val uri: Uri, val startUs: Long = 0L, val endUs: Long = Long.MAX_VALUE)

    private class Tracks(val ex: MediaExtractor, val video: Int, val audio: Int) {
        val vFmt: MediaFormat get() = ex.getTrackFormat(video)
        val aFmt: MediaFormat? get() = if (audio >= 0) ex.getTrackFormat(audio) else null
    }

    private fun openTracks(context: Context, uri: Uri): Tracks {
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

    /** 모든 구간의 영상·소리 형식이 같은지 (같아야 무손실로 붙일 수 있다) */
    fun compatible(context: Context, uris: List<Uri>): Boolean {
        val ts = uris.distinct().map { openTracks(context, it) }
        try {
            val f = ts.first()
            return ts.all { sameVideo(f.vFmt, it.vFmt) && sameAudio(f.aFmt, it.aFmt) }
        } finally {
            ts.forEach { it.ex.release() }
        }
    }

    /**
     * 구간들을 차례로 이어 붙여 [output]을 만든다. 형식이 다르면 아무것도 쓰지 않고 null.
     * [scenesJson]을 주면, 구간 길이들을 받아 만든 장면 목록(JSON)을 메타데이터 트랙으로 함께 쓴다(한 번에 저장).
     * 돌려주는 값: 각 구간이 결과 영상에서 차지한 길이(µs).
     */
    fun assemble(context: Context, parts: List<Part>, output: File, scenesJson: ((List<Long>) -> String)?): List<Long>? {
        require(parts.isNotEmpty())
        if (!compatible(context, parts.map { it.uri })) return null

        output.delete()
        val first = openTracks(context, parts.first().uri)
        val vFmt = first.vFmt
        val aFmt = first.aFmt!!
        val maxSize = maxOf(vFmt.int(MediaFormat.KEY_MAX_INPUT_SIZE), aFmt.int(MediaFormat.KEY_MAX_INPUT_SIZE), 4 * 1024 * 1024)
        first.ex.release()

        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val durations = mutableListOf<Long>()
        var ok = false
        try {
            val rot = maxOf(0, vFmt.int(MediaFormat.KEY_ROTATION))
            if (rot != 0) muxer.setOrientationHint(rot)
            val outV = muxer.addTrack(vFmt)
            val outA = muxer.addTrack(aFmt)
            val outM = if (scenesJson != null) {
                try { muxer.addTrack(MediaFormat().apply { setString(MediaFormat.KEY_MIME, SCENES_MIME) }) }
                catch (e: Exception) { Log.w(TAG, "장면 정보 트랙을 넣을 수 없음(영상은 정상)", e); -1 }
            } else -1
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(maxSize)
            val info = MediaCodec.BufferInfo()
            var offsetUs = 0L
            for (part in parts) {
                val t = openTracks(context, part.uri)
                try {
                    t.ex.selectTrack(t.video)
                    t.ex.selectTrack(t.audio)
                    if (part.startUs > 0) t.ex.seekTo(part.startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    var maxEnd = part.startUs
                    while (true) {
                        buffer.clear()
                        val size = t.ex.readSampleData(buffer, 0)
                        if (size < 0) break
                        val pts = t.ex.sampleTime
                        val track = t.ex.sampleTrackIndex
                        if (pts >= part.endUs) {
                            // 이 트랙은 구간 끝. 두 트랙 모두 끝나면 멈춘다
                            t.ex.unselectTrack(track)
                            if (t.ex.sampleTrackIndex < 0) break
                            continue
                        }
                        if (pts >= part.startUs) {
                            val outTrack = if (track == t.video) outV else outA
                            info.set(
                                0, size, offsetUs + (pts - part.startUs),
                                if (t.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
                            )
                            muxer.writeSampleData(outTrack, buffer, info)
                            maxEnd = maxOf(maxEnd, pts)
                        }
                        t.ex.advance()
                    }
                    // 다음 구간은 이 구간의 마지막 프레임 바로 뒤(1/30초)부터
                    val dur = (maxEnd - part.startUs) + 33_334L
                    durations += dur
                    offsetUs += dur
                } finally {
                    t.ex.release()
                }
            }
            // 장면 목록은 길이가 다 정해진 뒤 맨 끝에 쓴다 (메타데이터 트랙의 유일한 샘플, 시각 0)
            if (outM >= 0) {
                val bytes = scenesJson!!(durations).toByteArray(Charsets.UTF_8)
                val mb = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.flip() }
                try {
                    muxer.writeSampleData(outM, mb, MediaCodec.BufferInfo().apply { set(0, bytes.size, 0L, 0) })
                } catch (e: Exception) { Log.w(TAG, "장면 정보 쓰기 실패(영상은 정상)", e) }
            }
            ok = true
        } finally {
            try { muxer.stop() } catch (_: Exception) { ok = false }
            muxer.release()
            if (!ok) output.delete()
        }
        return if (ok) durations else null
    }

    /** 영상 안에 넣어 둔 장면 목록(JSON). 없으면 null */
    fun readScenesJson(context: Context, uri: Uri): String? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            for (i in 0 until ex.trackCount) {
                if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) == SCENES_MIME) {
                    ex.selectTrack(i)
                    val buf = ByteBuffer.allocateDirect(1 shl 20)
                    val n = ex.readSampleData(buf, 0)
                    if (n <= 0) return null
                    val bytes = ByteArray(n); buf.position(0); buf.limit(n); buf.get(bytes, 0, n)
                    return String(bytes, Charsets.UTF_8)
                }
            }
            return null
        } catch (e: Exception) {
            Log.w(TAG, "장면 정보 읽기 실패", e)
            return null
        } finally {
            ex.release()
        }
    }

    /** 영상 전체 길이(µs) */
    fun durationUs(context: Context, uri: Uri): Long {
        val t = openTracks(context, uri)
        try {
            return if (t.vFmt.containsKey(MediaFormat.KEY_DURATION)) t.vFmt.getLong(MediaFormat.KEY_DURATION) else 0L
        } finally { t.ex.release() }
    }

    private const val TAG = "MovieMerger"
}
