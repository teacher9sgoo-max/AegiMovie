// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie

import android.os.Environment

/**
 * 영상·화면 배치에 쓰는 고정값. 화면 비율 시뮬레이션(ratio-test.html)도 같은 값을 쓴다.
 */
object VideoSpec {
    /** 최종 영상은 항상 세로 1080x1920 (9:16). 장면마다 해상도가 같아야 무손실로 이어 붙일 수 있다. */
    const val OUT_W = 1080
    const val OUT_H = 1920
    const val VIDEO_BITRATE = 10_000_000

    /** 전면 카메라 작은 창: 너비·높이 모두 화면의 30%, 오른쪽 아래 구석. (NDC 좌표, 중심 기준) */
    const val PIP_SCALE = 0.30f
    const val PIP_OFFSET_X = 0.64f   // 오른쪽 여백 약 32px
    const val PIP_OFFSET_Y = 0.66f   // 아래쪽 여백 약 38px (CameraX 문서 기준 +y = 아래)

    /** 날짜: 왼쪽 아래 (캠코더식). 작은 창과 겹치지 않도록 왼쪽에 둔다. */
    const val DATE_LEFT = 48f
    const val DATE_BOTTOM = 56f
    const val DATE_TEXT_PX = 56f

    const val ALBUM = "애기무비"
    val RELATIVE_PATH: String = Environment.DIRECTORY_MOVIES + "/" + ALBUM + "/"
}
