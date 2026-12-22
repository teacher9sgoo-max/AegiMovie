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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 갤러리(공용 저장소) 'Movies/애기무비' 폴더 관리.
 * MediaStore로 저장한 파일은 앱을 지워도 남는다.
 */
object GalleryStore {

    data class Item(val uri: Uri, val name: String, val added: Long)

    private val collection: Uri
        get() = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** 폴더 안 영상, 최신순. 첫 번째가 지금까지 합쳐진 가장 긴 영상이다. */
    fun list(context: Context): List<Item> {
        val out = mutableListOf<Item>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED,
        )
        val sel = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Video.Media.IS_PENDING} = 0"
        val args = arrayOf("${VideoSpec.RELATIVE_PATH.trimEnd('/')}%")
        context.contentResolver.query(
            collection, projection, sel, args,
            "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media._ID} DESC",
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val addCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            while (c.moveToNext()) {
                out += Item(
                    ContentUris.withAppendedId(collection, c.getLong(idCol)),
                    c.getString(nameCol) ?: "",
                    c.getLong(addCol),
                )
            }
        }
        return out
    }

    /** 합친 결과를 갤러리에 새 파일로 저장한다. */
    fun save(context: Context, file: File): Uri {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "애기무비_$stamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, VideoSpec.RELATIVE_PATH)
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

    /** 이 앱이 만든 파일은 바로 지워진다. 지우지 못한 것(재설치 전 파일 등)을 돌려준다. */
    fun deleteDirect(context: Context, uris: List<Uri>): List<Uri> =
        uris.filter { uri ->
            try {
                context.contentResolver.delete(uri, null, null) <= 0
            } catch (e: SecurityException) {
                true
            }
        }

    /** 앱이 만든 게 아닌 파일은 사용자 확인 창으로 지운다(Android 11+는 휴지통이 아닌 삭제 확인). */
    fun deleteRequest(context: Context, uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        } else {
            // Android 10은 한 번에 한 파일씩만 확인 받을 수 있다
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
}
