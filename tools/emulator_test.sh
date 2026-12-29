#!/usr/bin/env bash
# 애기무비 (AegiMovie) — made by eom
# 실제 안드로이드 에뮬레이터(Galaxy S23 해상도)에서
#  폴더 만들기 → 촬영(일시정지·이어찍기·마무리) → 전체 영상 1개(장면 1) → 두 번째 장면 → 전체 영상 여전히 1개(장면 2)
# 를 끝까지 검사한다.
set -u
PKG=com.eom.aegimovie
OUT=emulator-out
FOLDER=test
mkdir -p "$OUT"; : > "$OUT/result.txt"
FAIL=0
pass(){ echo "PASS $1" | tee -a "$OUT/result.txt"; }
fail(){ echo "FAIL $1" | tee -a "$OUT/result.txt"; FAIL=1; }
shot(){ adb exec-out screencap -p > "$OUT/$1.png"; }

# --- S23 화면: 1080x2340, 480dpi(=360x780dp), 3버튼 내비(삼성 기본값) ---
adb shell wm size 1080x2340
adb shell wm density 480
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton || true

APK=$(ls apk/*.apk 2>/dev/null || ls app/build/outputs/apk/release/*.apk)
adb install -r $APK && pass "설치" || { fail "설치"; exit 1; }
for p in CAMERA RECORD_AUDIO READ_MEDIA_VIDEO; do adb shell pm grant $PKG android.permission.$p || true; done

adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 6
shot 01_폴더목록

# 화면에서 글자(text) 또는 설명(content-desc)으로 위치 찾기
find_xy(){
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  python3 - "$OUT/ui.xml" "$1" <<'EOF'
import re,sys
x=open(sys.argv[1],encoding='utf-8').read(); key=sys.argv[2]
for node in re.findall(r'<node [^>]*>',x):
    if f'text="{key}"' in node or f'content-desc="{key}"' in node:
        a,b,c,d=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',node).groups())
        print((a+c)//2,(b+d)//2); break
EOF
}
tap_text(){ read X Y <<< "$(find_xy "$1")"; if [ -n "${X:-}" ]; then adb shell input tap $X $Y; return 0; else return 1; fi; }

tap_text "+ 새 폴더" && pass "새 폴더 버튼" || fail "새 폴더 버튼"
sleep 1; adb shell input text "$FOLDER"; sleep 1
tap_text "만들기" && pass "폴더 만들기" || fail "폴더 만들기"
sleep 2; shot 02_빈폴더

count(){ # $1 = 장면|전체
  adb shell content query --uri content://media/external/video/media --projection _display_name:relative_path \
    | grep "relative_path=Movies/애기무비/$FOLDER/" | grep -c "_$1" ; }

scene(){ # $1 = 이름
  tap_text "촬영하기" || { fail "$1 촬영하기 버튼"; return; }
  sleep 7; shot "$1_a_카메라"
  read BX BY <<< "$(find_xy '촬영 버튼')"
  if [ -z "${BX:-}" ]; then fail "$1 촬영 버튼 찾기"; return; fi
  [ "$BY" -gt 1920 ] && pass "$1 S23 배치: 버튼이 미리보기 아래 (y=$BY)" || fail "$1 S23 배치 (y=$BY)"
  grep -q "카메라 화면이 나오지 않아요" "$OUT/ui.xml" && fail "$1 미리보기 안 나옴" || pass "$1 미리보기 연결"
  adb shell input tap $BX $BY; sleep 3; shot "$1_b_촬영중"
  adb shell input tap $BX $BY; sleep 2; shot "$1_c_일시정지"
  adb shell input tap $BX $BY; sleep 3
  adb shell input swipe $BX $BY $BX $BY 1500; sleep 2; shot "$1_d_처리중"
  for i in $(seq 1 60); do
    sleep 2
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
    adb shell cat /sdcard/u.xml | grep -q "눌러서 촬영 시작" && break
  done
  shot "$1_e_완료"
  adb shell input keyevent KEYCODE_BACK; sleep 2; shot "$1_f_폴더"
}

ui_has(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -q "$1"; }

scene 장면1
M=$(count 전체)
[ "$M" = "1" ] && pass "첫 촬영 → 갤러리에 전체 영상 1개" || fail "첫 촬영 후 전체 영상 $M개"
ui_has "장면 1개" && pass "폴더 화면: 장면 1개" || fail "폴더 화면 장면 수(1)"

scene 장면2
M=$(count 전체)
[ "$M" = "1" ] && pass "두 번째 촬영 → 전체 영상 여전히 1개 (이어 붙임)" || fail "두 번째 촬영 후 전체 영상 $M개"
ui_has "장면 2개" && pass "폴더 화면: 장면 2개로 나뉘어 보임" || fail "폴더 화면 장면 수(2)"

# 장면별 보기: 두 번째 장면을 눌러 플레이어가 열리는지
tap_text "#2  $(date +%Y). $(date +%-m). $(date +%-d)." ; sleep 4; shot 장면2_플레이어
ui_has "장면 2/2" && pass "장면별 보기: 2번째 장면부터 재생" || fail "장면별 보기"
adb shell input keyevent KEYCODE_BACK; sleep 2

# 전체 영상 꺼내서 길이·해상도 확인
adb pull "/sdcard/Movies/애기무비/$FOLDER/" "$OUT/gallery" >/dev/null 2>&1
F=$(ls "$OUT"/gallery/*_전체*.mp4 2>/dev/null | head -1)
if [ -n "$F" ]; then
  DUR=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$F")
  RES=$(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "$F")
  echo "전체 영상 길이 ${DUR}s, 해상도 $RES" | tee -a "$OUT/result.txt"
  awk "BEGIN{exit !($DUR>8)}" && pass "전체 영상 길이 > 8초 (두 장면)" || fail "전체 영상 길이 $DUR"
  [ "$RES" = "1080,1920" ] && pass "해상도 1080x1920" || fail "해상도 $RES"
  ffmpeg -v error -ss 1 -i "$F" -frames:v 1 "$OUT/frame_장면1.png" -y
  ffmpeg -v error -sseof -1 -i "$F" -frames:v 1 "$OUT/frame_장면2.png" -y
else
  fail "전체 영상 꺼내기"
fi

adb logcat -d > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && fail "앱 비정상 종료 기록 있음" || pass "비정상 종료 없음"
echo "----"; cat "$OUT/result.txt"
exit $FAIL
