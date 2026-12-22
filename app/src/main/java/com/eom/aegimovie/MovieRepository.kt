// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 촬영이 끝난 장면을 갤러리의 하나뿐인 '애기무비' 영상 뒤에 붙인다.
 *
 * 안전 순서: 새 합본을 갤러리에 다 저장한 다음에만 예전 파일을 지운다.
 * 처리 중 앱이 꺼져도 원본 장면은 pending 폴더에 남아 있어 다음 실행 때 이어서 처리한다.
 */
class MovieRepository(private val context: Context) {

    data class Result(val savedUri: Uri, val deleteRequest: IntentSender?)

    private val pendingDir = File(context.filesDir, "pending").apply { mkdirs() }
    private val workDir = File(context.cacheDir, "work").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("aegimovie", Context.MODE_PRIVATE)

    /** 새 녹화 파일 경로. 이름에 촬영 시각을 담아, 나중에 처리해도 촬영 날짜가 정확하게 새겨진다. */
    fun newRawFile(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date())
        return File(pendingDir, "raw_$stamp.mp4")
    }

    /** 아직 처리되지 않은 장면(오래된 순). */
    fun pendingRaws(): List<File> =
        pendingDir.listFiles { f -> f.name.startsWith("raw_") && f.name.endsWith(".mp4") && f.length() > 0 }
            ?.sortedBy { it.name } ?: emptyList()

    fun discard(raw: File) { raw.delete() }

    private fun dateTextOf(raw: File): String {
        val m = Regex("""raw_(\d{4})(\d{2})(\d{2})_""").find(raw.name)
        return if (m != null) {
            val (y, mo, d) = m.destructured
            "$y. ${mo.toInt()}. ${d.toInt()}."
        } else SimpleDateFormat("yyyy. M. d.", Locale.KOREA).format(Date(raw.lastModified()))
    }

    var lastSavedUri: Uri?
        get() = prefs.getString("lastSaved", null)?.let(Uri::parse)
        private set(v) { prefs.edit().putString("lastSaved", v?.toString()).apply() }

    suspend fun process(raw: File, onStep: (String, Int) -> Unit): Result {
        // 저장까지 끝났는데 원본 정리 전에 꺼졌던 경우: 같은 장면을 두 번 붙이지 않는다
        if (prefs.getString("doneRaw", null) == raw.name) {
            raw.delete()
            val existing = withContext(Dispatchers.IO) { GalleryStore.list(context) }
            val keep = existing.firstOrNull() ?: return Result(lastSavedUri ?: Uri.EMPTY, null)
            return cleanup(keep.uri, existing)
        }

        val date = dateTextOf(raw)
        val stamped = File(workDir, "stamped.mp4")
        onStep("날짜 새기는 중", 0)
        MovieMerger.stampSegment(context, raw, date, stamped) { onStep("날짜 새기는 중", it) }

        val existing = withContext(Dispatchers.IO) { GalleryStore.list(context) }
        val base = existing.firstOrNull()

        val finalFile: File = if (base == null) {
            stamped   // 첫 장면
        } else {
            val merged = File(workDir, "merged.mp4")
            onStep("이전 영상 뒤에 붙이는 중", 0)
            val inputs = listOf(base.uri, Uri.fromFile(stamped))
            val fast = withContext(Dispatchers.IO) {
                try {
                    MovieMerger.remuxConcat(context, inputs, merged)
                } catch (e: Exception) {
                    Log.w(TAG, "무손실 이어붙이기 실패 → 다시 인코딩", e)
                    false
                }
            }
            if (!fast) {
                onStep("형식을 맞춰 붙이는 중 (처음 한 번만 오래 걸려요)", 0)
                MovieMerger.transcodeConcat(context, inputs, merged) {
                    onStep("형식을 맞춰 붙이는 중 (처음 한 번만 오래 걸려요)", it)
                }
            }
            merged
        }

        onStep("갤러리에 저장하는 중", 100)
        val saved = withContext(Dispatchers.IO) { GalleryStore.save(context, finalFile) }
        prefs.edit().putString("doneRaw", raw.name).commit()
        lastSavedUri = saved
        raw.delete()
        workDir.listFiles()?.forEach { it.delete() }
        return cleanup(saved, existing)
    }

    /** 방금 저장한 것 외의 예전 파일을 지운다. 앱이 만든 게 아니면 사용자 확인이 필요하다. */
    private suspend fun cleanup(keep: Uri, existing: List<GalleryStore.Item>): Result {
        val old = existing.map { it.uri }.filter { it != keep }
        val notDeleted = withContext(Dispatchers.IO) { GalleryStore.deleteDirect(context, old) }
        return Result(keep, GalleryStore.deleteRequest(context, notDeleted))
    }

    /** 앱 시작 시: 확인 창 없이 지울 수 있는 중복 파일만 정리한다. */
    suspend fun tidyQuietly() = withContext(Dispatchers.IO) {
        val all = GalleryStore.list(context)
        if (all.size > 1) GalleryStore.deleteDirect(context, all.drop(1).map { it.uri })
    }

    fun latestUri(): Uri? = GalleryStore.list(context).firstOrNull()?.uri

    private companion object { const val TAG = "MovieRepository" }
}
