// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 폴더마다 전체 영상 파일 하나만 둔다: 갤러리 'Movies/애기무비/<폴더>/<폴더>_전체.mp4'
 *  - 새로 찍은 장면은 그 뒤에 이어 붙여 새 파일로 저장한 뒤, 예전 파일을 지운다(덮어쓰기와 같은 결과)
 *  - 장면 구분(촬영 시각·길이)은 영상 안의 메타데이터 트랙 + 앱 캐시에 기록해 앱에서 장면별로 본다
 *
 * 안전장치: 찍은 원본은 앱 안 pending 폴더에 두었다가, 새 전체 영상 저장이 끝난 뒤에만 지운다.
 * 예전 전체 영상은 새 파일이 다 저장된 다음에만 지운다.
 */
class MovieRepository(private val context: Context) {

    /** 장면: 촬영 시각(yyyyMMdd_HHmmss)과 길이. 시작 위치는 앞 장면 길이의 합 */
    data class Scene(val stamp: String, val durUs: Long)

    data class SceneView(val index: Int, val stamp: String, val startUs: Long, val durUs: Long)

    data class FolderInfo(
        val name: String,
        val sceneCount: Int,
        val totalMs: Long,
        val lastStamp: String,
        val movieUri: Uri?,
    )

    private val pendingDir = File(context.filesDir, "pending").apply { mkdirs() }
    private val workDir = File(context.cacheDir, "work").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("aegimovie", Context.MODE_PRIVATE)

    // ---------------- 설정 ----------------
    var camChoice: CameraController.Choice
        get() = runCatching { CameraController.Choice.valueOf(prefs.getString("cam", "BACK")!!) }
            .getOrDefault(CameraController.Choice.BACK)
        set(v) { prefs.edit().putString("cam", v.name).apply() }
    var stampDate: Boolean
        get() = prefs.getBoolean("stampDate", true)
        set(v) { prefs.edit().putBoolean("stampDate", v).apply() }
    var recordSound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) { prefs.edit().putBoolean("sound", v).apply() }

    // ---------------- 폴더 ----------------
    private var createdFolders: Set<String>
        get() = prefs.getStringSet("folders", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("folders", v).apply() }

    fun createFolder(raw: String): String? {
        val name = VideoSpec.cleanFolderName(raw)
        if (name.isEmpty()) return null
        createdFolders = createdFolders + name
        return name
    }

    fun forgetEmptyFolder(name: String) { createdFolders = createdFolders - name }

    suspend fun folders(): List<FolderInfo> = withContext(Dispatchers.IO) {
        val items = runCatching { GalleryStore.all(context) }.getOrDefault(emptyList())
        val names = (items.filter { it.isMerged }.map { it.folder } + createdFolders).toSortedSet()
        names.map { n ->
            val movie = items.filter { it.folder == n && it.isMerged }.maxByOrNull { it.added }
            val scenes = if (movie != null) scenesOf(movie.uri) else emptyList()
            FolderInfo(
                name = n,
                sceneCount = scenes.size,
                totalMs = scenes.sumOf { it.durUs } / 1000,
                lastStamp = scenes.lastOrNull()?.stamp ?: "",
                movieUri = movie?.uri,
            )
        }.sortedByDescending { it.lastStamp.ifEmpty { "99999999" } } // 빈 새 폴더는 맨 위
    }

    /** 폴더의 전체 영상 (정리 전이면 여러 개일 수 있어 최신 것) */
    suspend fun movie(folder: String): GalleryStore.Item? =
        withContext(Dispatchers.IO) { runCatching { GalleryStore.merged(context, folder).firstOrNull() }.getOrNull() }

    suspend fun sceneViews(folder: String): Pair<Uri?, List<SceneView>> = withContext(Dispatchers.IO) {
        val m = movie(folder) ?: return@withContext null to emptyList()
        var start = 0L
        m.uri to scenesOf(m.uri).mapIndexed { i, s -> SceneView(i, s.stamp, start, s.durUs).also { start += s.durUs } }
    }

    // ---------------- 장면 목록 (영상 안 메타데이터 + 앱 캐시) ----------------
    private fun toJson(scenes: List<Scene>): String = JSONObject().apply {
        put("app", "AegiMovie by eom"); put("v", 1)
        put("scenes", JSONArray().apply { scenes.forEach { put(JSONObject().put("s", it.stamp).put("d", it.durUs)) } })
    }.toString()

    private fun fromJson(json: String): List<Scene>? = runCatching {
        val arr = JSONObject(json).getJSONArray("scenes")
        (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Scene(o.getString("s"), o.getLong("d")) } }
    }.getOrNull()

    private fun cache(uri: Uri, scenes: List<Scene>) {
        prefs.edit().putString("scenes:$uri", toJson(scenes)).apply()
    }

    /** 전체 영상의 장면 목록. 캐시 → 영상 안 정보 → (둘 다 없으면) 영상 전체를 장면 하나로 */
    private fun scenesOf(uri: Uri): List<Scene> {
        prefs.getString("scenes:$uri", null)?.let { fromJson(it) }?.let { return it }
        MovieMerger.readScenesJson(context, uri)?.let { fromJson(it) }?.let { cache(uri, it); return it }
        val dur = runCatching { MovieMerger.durationUs(context, uri) }.getOrDefault(0L)
        return listOf(Scene("", dur)).also { cache(uri, it) }
    }

    // ---------------- 녹화 원본 ----------------
    fun newRawFile(folder: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date())
        File(pendingDir, "raw_$stamp.txt").writeText(folder)
        return File(pendingDir, "raw_$stamp.mp4")
    }

    data class Pending(val raw: File, val folder: String)

    fun pendingRaws(): List<Pending> =
        (pendingDir.listFiles { f -> f.name.startsWith("raw_") && f.name.endsWith(".mp4") } ?: emptyArray())
            .sortedBy { it.name }
            .mapNotNull { raw ->
                val side = File(pendingDir, raw.name.replace(".mp4", ".txt"))
                if (raw.length() == 0L) { raw.delete(); side.delete(); return@mapNotNull null }
                val folder = side.takeIf { it.exists() }?.readText()?.trim().orEmpty().ifEmpty { VideoSpec.ROOT_NAME }
                Pending(raw, folder)
            }

    fun discard(raw: File) {
        raw.delete()
        File(pendingDir, raw.name.replace(".mp4", ".txt")).delete()
    }

    private fun stampOf(raw: File) = Regex("""raw_(\d{8}_\d{6})""").find(raw.name)?.groupValues?.get(1)
        ?: SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date(raw.lastModified()))

    private fun dateTextOf(stamp: String) =
        "${stamp.substring(0, 4)}. ${stamp.substring(4, 6).toInt()}. ${stamp.substring(6, 8).toInt()}."

    // ---------------- 장면 추가 ----------------
    /** 새 장면을 전체 영상 뒤에 붙인다. 돌려주는 값: 확인 창이 필요한 예전 파일 삭제 요청(없으면 null) */
    suspend fun process(p: Pending, onStep: (String, Int) -> Unit): IntentSender? {
        val stamp = stampOf(p.raw)

        // 저장까지 끝났는데 원본 정리 전에 꺼졌던 경우: 같은 장면을 두 번 붙이지 않는다
        if (prefs.getString("doneRaw", null) == p.raw.name) {
            discard(p.raw)
            return null
        }

        val stamped = File(workDir, "stamped.mp4")
        val label = if (stampDate) "날짜 새기는 중" else "장면 정리 중"
        onStep(label, 0)
        MovieMerger.stampSegment(context, p.raw, if (stampDate) dateTextOf(stamp) else null, stamped) { onStep(label, it) }

        val old = movie(p.folder)
        val out = File(workDir, "movie.mp4")
        val newScenes: List<Scene>
        onStep(if (old == null) "전체 영상 만드는 중" else "전체 영상 뒤에 붙이는 중", 0)

        if (old == null) {
            val d = withContext(Dispatchers.IO) {
                MovieMerger.assemble(context, listOf(MovieMerger.Part(Uri.fromFile(stamped))), out) { d -> toJson(listOf(Scene(stamp, d[0]))) }
            } ?: error("장면을 저장할 수 없어요")
            newScenes = listOf(Scene(stamp, d[0]))
        } else {
            val oldScenes = withContext(Dispatchers.IO) { scenesOf(old.uri) }
            val parts = listOf(MovieMerger.Part(old.uri), MovieMerger.Part(Uri.fromFile(stamped)))
            val d = withContext(Dispatchers.IO) {
                try {
                    MovieMerger.assemble(context, parts, out) { d -> toJson(fitTo(oldScenes, d[0]) + Scene(stamp, d[1])) }
                } catch (e: Exception) {
                    Log.w(TAG, "무손실 이어 붙이기 실패 → 다시 인코딩", e); null
                }
            }
            if (d != null) {
                newScenes = fitTo(oldScenes, d[0]) + Scene(stamp, d[1])
            } else {
                // 폰을 바꾸는 등 형식이 다를 때만: 전체를 한 번 다시 인코딩
                val tmp = File(workDir, "transcoded.mp4")
                MovieMerger.transcodeConcat(context, parts.map { it.uri }, tmp) { onStep("형식을 맞춰 붙이는 중 (이번만 오래 걸려요)", it) }
                val total = withContext(Dispatchers.IO) { MovieMerger.durationUs(context, Uri.fromFile(tmp)) }
                val oldTotal = oldScenes.sumOf { it.durUs }
                newScenes = oldScenes + Scene(stamp, maxOf(total - oldTotal, 1L))
                withContext(Dispatchers.IO) { tmp.copyTo(out, overwrite = true); tmp.delete(); writeWithScenes(out, newScenes) }
            }
        }

        onStep("갤러리에 저장하는 중", 100)
        val saved = withContext(Dispatchers.IO) { GalleryStore.save(context, out, p.folder, "${p.folder}${VideoSpec.MERGED_TAG}.mp4") }
        cache(saved, newScenes)
        prefs.edit().putString("doneRaw", p.raw.name).commit()
        discard(p.raw)
        stamped.delete(); out.delete()
        return removeOld(p.folder, keep = saved)
    }

    /** 앞 장면들의 길이 합이 실제 길이와 같도록 마지막 장면 길이를 맞춘다 */
    private fun fitTo(scenes: List<Scene>, totalUs: Long): List<Scene> {
        if (scenes.isEmpty()) return listOf(Scene("", totalUs))
        val head = scenes.dropLast(1)
        val last = scenes.last()
        return head + last.copy(durUs = maxOf(totalUs - head.sumOf { it.durUs }, 1L))
    }

    /** [file]에 장면 목록 메타데이터를 넣어 다시 쓴다 (다시 인코딩 없음) */
    private fun writeWithScenes(file: File, scenes: List<Scene>) {
        val tmp = File(workDir, "withmeta.mp4")
        val ok = runCatching {
            MovieMerger.assemble(context, listOf(MovieMerger.Part(Uri.fromFile(file))), tmp) { toJson(scenes) }
        }.getOrNull() != null
        if (ok) { tmp.copyTo(file, overwrite = true) }
        tmp.delete()
    }

    /** 새 전체 영상만 남기고 예전 것을 지운다 */
    private suspend fun removeOld(folder: String, keep: Uri): IntentSender? = withContext(Dispatchers.IO) {
        val old = GalleryStore.merged(context, folder).map { it.uri }.filter { it != keep }
        old.forEach { prefs.edit().remove("scenes:$it").apply() }
        GalleryStore.deleteRequest(context, GalleryStore.deleteDirect(context, old))
    }

    // ---------------- 장면 지우기 ----------------
    /** 장면 하나를 빼고 전체 영상을 다시 저장한다 (잘라 붙이기, 다시 인코딩 없음) */
    suspend fun deleteScene(folder: String, index: Int, onStep: (String, Int) -> Unit): IntentSender? {
        val old = movie(folder) ?: return null
        val scenes = withContext(Dispatchers.IO) { scenesOf(old.uri) }
        if (index !in scenes.indices) return null
        val keep = scenes.filterIndexed { i, _ -> i != index }
        if (keep.isEmpty()) {
            // 마지막 장면을 지우면 전체 영상 파일도 지운다 (폴더는 남김)
            createdFolders = createdFolders + folder
            return withContext(Dispatchers.IO) {
                prefs.edit().remove("scenes:${old.uri}").apply()
                GalleryStore.deleteRequest(context, GalleryStore.deleteDirect(context, listOf(old.uri)))
            }
        }
        onStep("장면을 빼고 다시 저장하는 중", 0)
        var start = 0L
        val parts = mutableListOf<MovieMerger.Part>()
        scenes.forEachIndexed { i, s ->
            val end = if (i == scenes.lastIndex) Long.MAX_VALUE else start + s.durUs
            if (i != index) parts += MovieMerger.Part(old.uri, start, end)
            start += s.durUs
        }
        val out = File(workDir, "movie.mp4")
        val d = withContext(Dispatchers.IO) {
            MovieMerger.assemble(context, parts, out) { d -> toJson(keep.mapIndexed { i, s -> s.copy(durUs = d[i]) }) }
        } ?: error("장면을 지울 수 없어요")
        val newScenes = keep.mapIndexed { i, s -> s.copy(durUs = d[i]) }
        onStep("갤러리에 저장하는 중", 100)
        val saved = withContext(Dispatchers.IO) { GalleryStore.save(context, out, folder, "$folder${VideoSpec.MERGED_TAG}.mp4") }
        cache(saved, newScenes)
        out.delete()
        return removeOld(folder, keep = saved)
    }

    private companion object { const val TAG = "MovieRepository" }
}
