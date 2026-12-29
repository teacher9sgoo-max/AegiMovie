// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.os.Environment

/**
 * 영상·화면 배치·저장 위치 고정값. 화면 비율 시뮬레이션(tools/)도 같은 값을 쓴다.
 */
object VideoSpec {
    /** 모든 장면은 세로 1080x1920 (9:16)으로 맞춘다. 형식이 같아야 다시 인코딩 없이 이어 붙일 수 있다. */
    const val OUT_W = 1080
    const val OUT_H = 1920
    const val VIDEO_BITRATE = 10_000_000

    /** 전면 카메라 작은 창: 너비·높이 30%, 오른쪽 아래. (CameraX NDC 좌표, 중심 기준, +y = 아래) */
    const val PIP_SCALE = 0.30f
    const val PIP_OFFSET_X = 0.64f
    const val PIP_OFFSET_Y = 0.66f

    /** 날짜: 왼쪽 아래 (캠코더식) */
    const val DATE_LEFT = 48f
    const val DATE_BOTTOM = 56f
    const val DATE_TEXT_PX = 56f

    /** 갤러리 저장 위치: Movies/애기무비/<폴더이름>/ */
    const val ROOT_NAME = "애기무비"
    val ROOT: String = Environment.DIRECTORY_MOVIES + "/" + ROOT_NAME + "/"
    fun folderPath(folder: String) = "$ROOT$folder/"

    /** 파일 이름 규칙: 장면은 "<폴더>_장면_yyyyMMdd_HHmmss.mp4", 합본은 "<폴더>_전체.mp4" */
    const val CLIP_TAG = "_장면_"
    const val MERGED_TAG = "_전체"

    /** 폴더 이름에 쓸 수 없는 글자 제거 */
    fun cleanFolderName(raw: String): String =
        raw.trim().replace(Regex("""[\\/:*?"<>|]"""), "").replace(Regex("\\s+"), " ").take(30)
}
