// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * 갤러리(공용 저장소) 'Movies/애기무비/<폴더>' 관리.
 * MediaStore로 저장한 파일은 앱을 지워도 남고, 앱을 다시 깔면 이 목록으로 폴더·장면을 그대로 복원한다.
 */
object GalleryStore {

    data class Item(
        val uri: Uri,
        val name: String,
        val folder: String,
        val added: Long,
        val durationMs: Long,
    ) {
        val isClip get() = name.contains(VideoSpec.CLIP_TAG)
        val isMerged get() = name.contains(VideoSpec.MERGED_TAG)
        /** 파일 이름의 촬영 시각 (yyyyMMdd_HHmmss). 정렬과 날짜 표시에 쓴다. */
        val stamp: String get() = Regex("""(\d{8}_\d{6})""").find(name)?.value ?: ""
    }

    private val collection: Uri
        get() = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** 애기무비 아래 모든 영상 */
    fun all(context: Context): List<Item> {
        val out = mutableListOf<Item>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.RELATIVE_PATH,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION,
        )
        val sel = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Video.Media.IS_PENDING} = 0"
        val args = arrayOf("${VideoSpec.ROOT}%")
        context.contentResolver.query(collection, projection, sel, args, null)?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameC = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val pathC = c.getColumnIndexOrThrow(MediaStore.Video.Media.RELATIVE_PATH)
            val addC = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val durC = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            while (c.moveToNext()) {
                val path = c.getString(pathC) ?: continue
                val folder = path.removePrefix(VideoSpec.ROOT).trimEnd('/')
                if (folder.isEmpty() || folder.contains('/')) continue // 이전 버전 파일·하위 폴더는 건너뜀
                out += Item(
                    uri = ContentUris.withAppendedId(collection, c.getLong(idC)),
                    name = c.getString(nameC) ?: "",
                    folder = folder,
                    added = c.getLong(addC),
                    durationMs = if (c.isNull(durC)) 0L else c.getLong(durC),
                )
            }
        }
        return out
    }

    /** 폴더의 장면들, 촬영 순서대로 */
    fun clips(context: Context, folder: String): List<Item> =
        all(context).filter { it.folder == folder && it.isClip }.sortedBy { it.stamp }

    /** 폴더의 합본(보통 1개, 정리 전이면 여러 개일 수 있음), 최신순 */
    fun merged(context: Context, folder: String): List<Item> =
        all(context).filter { it.folder == folder && it.isMerged }.sortedByDescending { it.added }

    fun save(context: Context, file: File, folder: String, displayName: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, VideoSpec.folderPath(folder))
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: error("갤러리에 저장할 수 없어요")
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 20) } }
                ?: error("갤러리 파일을 열 수 없어요")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    /** 앱이 만든 파일은 바로 지워진다. 지우지 못한 것(재설치 전 파일 등)을 돌려준다. */
    fun deleteDirect(context: Context, uris: List<Uri>): List<Uri> =
        uris.filter { uri ->
            try {
                context.contentResolver.delete(uri, null, null) <= 0
            } catch (e: SecurityException) {
                true
            }
        }

    /** 앱이 만든 게 아닌 파일은 사용자 확인 창으로 지운다. */
    fun deleteRequest(context: Context, uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        } else {
            try {
                context.contentResolver.delete(uris.first(), null, null)
                null
            } catch (e: RecoverableSecurityException) {
                e.userAction.actionIntent.intentSender
            } catch (e: SecurityException) {
                null
            }
        }
    }

    /** 갤러리 영상을 앱 작업 폴더로 복사 (장면이 1개일 때 합본 만들기용) */
    fun copyToFile(context: Context, uri: Uri, dest: File) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it, 1 shl 20) }
        } ?: error("영상을 읽을 수 없어요")
    }
}
