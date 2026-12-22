// 애기무비 (AegiMovie) — made by eom
package com.eom.aegimovie.ui

/**
 * 화면 배치 계산(단위: dp). 기준 기기: Galaxy S23 (360 x 780dp, 19.5:9).
 *
 * 목표
 *  - 촬영될 9:16 화면 전체가 잘리지 않고 보인다 (보이는 그대로 찍힘)
 *  - 버튼이 미리보기를 가리지 않는다
 *  - 상태바·내비게이션바(안전 영역)를 침범하지 않는다
 *  - S23에서는 제스처/3버튼 내비 모두 미리보기가 가로를 꽉 채운다 (360 x 640dp)
 *
 * 하단 조작부 높이를 남는 공간에 맞춰 92~140dp 사이로 늘였다 줄인다.
 *  - 112dp 이상: 안내문 + 버튼 + by eom
 *  - 92~111dp(간결 모드, 예: S23 3버튼 내비): 안내문은 미리보기 위쪽 작은 띠로 옮긴다
 * 같은 공식을 tools/ 시뮬레이터에서도 그대로 쓴다.
 */
data class ScreenLayout(
    val previewLeft: Float,
    val previewTop: Float,
    val previewW: Float,
    val previewH: Float,
    val rounded: Boolean,
    val controlsTop: Float,
    val controlsH: Float,
    val compact: Boolean,
    val buttonSize: Float,
) {
    companion object {
        const val CTRL_MIN = 92f
        const val CTRL_NORMAL = 112f
        const val CTRL_MAX = 140f
        const val GAP = 8f

        fun compute(w: Float, h: Float, topInset: Float, bottomInset: Float): ScreenLayout {
            val fullH = w * 16f / 9f
            val free = h - bottomInset - fullH

            if (free >= CTRL_MIN) {
                // 가로를 꽉 채움. 남는 높이가 있으면 상태바 아래로 내려 겹침을 줄인다.
                val ch = minOf(free, CTRL_MAX)
                val spare = free - ch
                return make(0f, minOf(topInset, spare), w, fullH, false, h - bottomInset - ch, ch)
            }

            val ch = CTRL_NORMAL
            val room = h - bottomInset - ch
            if (room >= fullH * 0.88f) {
                // 거의 꽉 참: 상단부터 높이에 맞추고 좌우에 얇은 여백
                val pw = room * 9f / 16f
                return make((w - pw) / 2f, 0f, pw, room, false, room, ch)
            }
            // 짧은 화면(16:9 폰)·태블릿: 상태바 아래에 둥근 모서리로 띄운다
            var ph = maxOf(room - topInset - GAP, 120f)
            var pw = ph * 9f / 16f
            if (pw > w - 2 * GAP) { pw = w - 2 * GAP; ph = pw * 16f / 9f }  // 분할 화면 등 대비
            return make((w - pw) / 2f, topInset + GAP, pw, ph, true, h - bottomInset - ch, ch)
        }

        private fun make(l: Float, t: Float, pw: Float, ph: Float, r: Boolean, ct: Float, ch: Float) =
            ScreenLayout(
                previewLeft = l, previewTop = t, previewW = pw, previewH = ph, rounded = r,
                controlsTop = ct, controlsH = ch,
                compact = ch < CTRL_NORMAL,
                buttonSize = if (ch < CTRL_NORMAL) 68f else if (ch < 130f) 72f else 80f,
            )
    }
}
