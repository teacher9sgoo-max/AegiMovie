#!/usr/bin/env bash
# 애기무비 (AegiMovie) — made by eom
# 실제 안드로이드 에뮬레이터(Galaxy S23 해상도)에서 설치·촬영·이어 붙이기를 끝까지 검사한다.
set -u
PKG=com.eom.aegimovie
OUT=emulator-out
mkdir -p "$OUT"
FAIL=0
pass(){ echo "PASS $1"; echo "PASS $1" >> "$OUT/result.txt"; }
fail(){ echo "FAIL $1"; echo "FAIL $1" >> "$OUT/result.txt"; FAIL=1; }
shot(){ adb exec-out screencap -p > "$OUT/$1.png"; }

# --- S23 화면: 1080x2340, 480dpi(=360x780dp), 3버튼 내비(삼성 기본값) ---
adb shell wm size 1080x2340
adb shell wm density 480
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton || true
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

APK=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null || ls apk/*.apk)
adb install -r $APK && pass "설치" || { fail "설치"; exit 1; }
for p in CAMERA RECORD_AUDIO READ_MEDIA_VIDEO; do adb shell pm grant $PKG android.permission.$p || true; done

adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 8
shot 01_실행

btn(){ # '촬영 버튼'의 중심 좌표
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  python3 - "$OUT/ui.xml" <<'EOF'
import re,sys
x=open(sys.argv[1],encoding='utf-8').read()
m=re.search(r'content-desc="촬영 버튼"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x) or \
  re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*content-desc="촬영 버튼"',x)
if m:
  a,b,c,d=map(int,m.groups()); print((a+c)//2,(b+d)//2)
EOF
}
read BX BY <<< "$(btn)"
if [ -n "${BX:-}" ]; then pass "촬영 버튼 찾음 ($BX,$BY)"; else fail "촬영 버튼 찾기"; BX=540; BY=2050; fi

# 버튼이 미리보기(위 1920px) 아래, 내비게이션 바(아래 144px) 위에 있는지
if [ "$BY" -gt 1920 ] && [ "$BY" -lt $((2340-144)) ]; then pass "S23 배치: 버튼이 미리보기 아래·내비바 위 (y=$BY)"; else fail "S23 배치 (y=$BY)"; fi

count(){ adb shell content query --uri content://media/external/video/media --projection _display_name:relative_path \
          | grep -c "relative_path=Movies/애기무비" ; }

scene(){ # $1=이름: 탭→3초→탭(일시정지)→2초→탭(이어)→3초→길게(완료)
  adb shell input tap $BX $BY; sleep 3; shot "$1_a_촬영중"
  adb shell input tap $BX $BY; sleep 2; shot "$1_b_일시정지"
  adb shell input tap $BX $BY; sleep 3
  adb shell input swipe $BX $BY $BX $BY 1500; sleep 2; shot "$1_c_처리중"
  for i in $(seq 1 60); do
    sleep 2
    if adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 && adb shell cat /sdcard/u.xml | grep -q "눌러서 촬영 시작"; then break; fi
  done
  shot "$1_d_완료"
}

scene 1일차
N=$(count); [ "$N" = "1" ] && pass "첫 장면 저장 → 갤러리 파일 1개" || fail "첫 장면 저장 (파일 $N개)"

# 다음 날처럼: 앱을 껐다 켜고 한 장면 더
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity; sleep 8
scene 2일차
N=$(count); [ "$N" = "1" ] && pass "두 번째 장면 이어 붙임 → 파일 여전히 1개" || fail "이어 붙이기 후 파일 $N개"

# 영상 꺼내서 길이·해상도·날짜 확인
adb pull "/sdcard/Movies/애기무비/" "$OUT/gallery" >/dev/null 2>&1
F=$(ls "$OUT"/gallery/*.mp4 2>/dev/null | head -1)
if [ -n "$F" ]; then
  DUR=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$F")
  RES=$(ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "$F")
  echo "영상 길이 ${DUR}s, 해상도 $RES" | tee -a "$OUT/result.txt"
  awk "BEGIN{exit !($DUR>8)}" && pass "합본 길이 > 8초 (두 장면, 일시정지 구간 제외)" || fail "합본 길이 $DUR"
  [ "$RES" = "1080,1920" ] && pass "해상도 1080x1920" || fail "해상도 $RES"
  ffmpeg -v error -ss 1 -i "$F" -frames:v 1 "$OUT/frame_장면1.png" -y
  ffmpeg -v error -sseof -1 -i "$F" -frames:v 1 "$OUT/frame_장면2.png" -y
else
  fail "갤러리 영상 꺼내기"
fi

adb logcat -d > "$OUT/logcat.txt"
grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && fail "앱 비정상 종료 기록 있음" || pass "비정상 종료 없음"
echo "----"; cat "$OUT/result.txt"
exit $FAIL
