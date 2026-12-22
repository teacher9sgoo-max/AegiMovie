# 애기무비 (AegiMovie) — made by eom
# Galaxy S23 가상 시뮬레이터 자동 시나리오 테스트 (Playwright)
import json, os, sys
from playwright.sync_api import sync_playwright

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "s23-shots")
os.makedirs(OUT, exist_ok=True)
results = []

def check(name, cond, detail=""):
    results.append({"test": name, "pass": bool(cond), "detail": detail})
    print(("PASS " if cond else "FAIL ") + name + (f"  [{detail}]" if detail else ""))

with sync_playwright() as p:
    b = p.chromium.launch()
    pg = b.new_page(viewport={"width": 920, "height": 840}, device_scale_factor=3)  # S23 = 3x (1080x2340px)
    pg.goto("file://" + os.path.join(HERE, "s23-simulator.html"))
    ev = lambda js: pg.evaluate(js)
    shot = lambda n: pg.locator("#phone").screenshot(path=os.path.join(OUT, n + ".png"))

    def btn_center():
        bb = pg.locator("#btn").bounding_box()
        return bb["x"] + bb["width"] / 2, bb["y"] + bb["height"] / 2

    def press(ms):
        x, y = btn_center()
        pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(ms); pg.mouse.up(); pg.wait_for_timeout(80)

    def rect(sel):
        return pg.locator(sel).bounding_box()

    # ---------- 1. 배치: 두 가지 내비게이션 ----------
    for nav, inset in (("buttons", 48), ("gesture", 24)):
        ev(f"App.setNav('{nav}')")
        L = ev("App.L")
        ph, pnl, phone = rect("#preview"), rect("#panel"), rect("#phone")
        btn, by = rect("#btn"), rect("#byeom")
        navtop = phone["y"] + 780 - inset
        check(f"[{nav}] 미리보기 가로 꽉 참 360x640", abs(L["w"] - 360) < .01 and abs(L["h"] - 640) < .01, f"{L['w']:.0f}x{L['h']:.0f}")
        check(f"[{nav}] 9:16 유지", abs(L["w"] / L["h"] - 9 / 16) < 1e-6)
        check(f"[{nav}] 조작부가 미리보기를 가리지 않음", ph["y"] + ph["height"] <= pnl["y"] + .01, f"미리보기 끝 {ph['y']+ph['height']-phone['y']:.0f} / 조작부 시작 {pnl['y']-phone['y']:.0f}")
        check(f"[{nav}] 촬영 버튼·by eom이 내비게이션 바 위", btn["y"] + btn["height"] <= navtop + .01 and by["y"] + by["height"] <= navtop + .01,
              f"버튼 {btn['width']:.0f}dp, 조작부 {L['ch']:.0f}dp")
        check(f"[{nav}] 촬영 버튼 터치 크기 ≥ 48dp", btn["width"] >= 48)
        check(f"[{nav}] 간결 모드 여부", L["compact"] == (nav == "buttons"), "3버튼=간결(안내문 위로), 제스처=일반")
        shot(f"01_{nav}_대기")
    ev("App.setNav('buttons')")

    # ---------- 2. 촬영 흐름 ----------
    press(120); check("짧게 누름 → 촬영 시작", ev("App.phase") == "Recording")
    pg.wait_for_timeout(1500); shot("02_촬영중")
    press(120); check("짧게 누름 → 일시정지", ev("App.phase") == "Paused")
    t_pause = ev("App.recMs"); pg.wait_for_timeout(800)
    check("일시정지 동안 시간이 멈춤", ev("App.recMs") == t_pause, f"{t_pause}ms")
    shot("03_일시정지")
    press(120); check("짧게 누름 → 이어 찍기", ev("App.phase") == "Recording")
    pg.wait_for_timeout(1000)
    press(400); check("0.4초 누름은 마무리 아님(일시정지)", ev("App.phase") == "Paused")
    press(120)
    x, y = btn_center(); pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(350); shot("04_길게누르는중"); pg.wait_for_timeout(450); pg.mouse.up()
    pg.wait_for_timeout(60); shot("05_처리중")
    pg.wait_for_timeout(1500)
    g = ev("App.gallery")
    check("길게 누름 → 마무리·저장", ev("App.phase") == "Idle" and len(g) == 1)
    check("첫 영상: 장면 1개, 날짜 2026. 12. 17.", len(g[0]["scenes"]) == 1 and g[0]["scenes"][0]["date"] == "2026. 12. 17.")
    shot("06_저장완료")

    # ---------- 4. 100일 뒤 이어 붙이기 ----------
    ev("App.addDays(100)")
    press(120); pg.wait_for_timeout(900); x, y = btn_center(); pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(800); pg.mouse.up()
    pg.wait_for_timeout(1500)
    g = ev("App.gallery")
    check("100일 뒤 장면이 뒤에 붙음 → 파일 1개", len(g) == 1 and len(g[0]["scenes"]) == 2, json.dumps([s["date"] for s in g[0]["scenes"]], ensure_ascii=False))
    check("장면 순서·날짜 (12.17 → 3.27)", [s["date"] for s in g[0]["scenes"]] == ["2026. 12. 17.", "2027. 3. 27."])

    # ---------- 5. 동시촬영 미지원 폰 ----------
    ev("App.setDual(false)"); ev("App.addDays(1)")
    press(120); pg.wait_for_timeout(700); x, y = btn_center(); pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(800); pg.mouse.up(); pg.wait_for_timeout(1500)
    sc = ev("App.gallery[0].scenes")
    check("미지원 폰은 후면만 촬영(PiP 없음)", len(sc) == 3 and sc[2]["dual"] is False)
    ev("App.setDual(true)")

    # ---------- 6. 처리 중 앱 강제종료 → 다시 실행 ----------
    ev("App.addDays(1)"); ev("App.crashNext=true")
    press(120); pg.wait_for_timeout(600); x, y = btn_center(); pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(800); pg.mouse.up(); pg.wait_for_timeout(1200)
    check("강제종료 시 원본 장면 보관", len(ev("App.pending")) == 1 and len(ev("App.gallery[0].scenes")) == 3)
    ev("App.restart()"); pg.wait_for_timeout(1500)
    check("재실행 후 한 번만 붙음(중복 없음)", len(ev("App.gallery")) == 1 and len(ev("App.gallery[0].scenes")) == 4 and len(ev("App.pending")) == 0)

    # ---------- 7. 앱 삭제·재설치 ----------
    ev("App.reinstall()")
    check("앱 삭제해도 갤러리 영상 유지", len(ev("App.gallery")) == 1)
    ev("App.addDays(1)")
    press(120); pg.wait_for_timeout(600); x, y = btn_center(); pg.mouse.move(x, y); pg.mouse.down(); pg.wait_for_timeout(800); pg.mouse.up(); pg.wait_for_timeout(1500)
    check("재설치 후에도 기존 영상 뒤에 붙음", len(ev("App.gallery[0].scenes")) == 5)
    check("예전 파일 삭제는 확인 창으로 요청", pg.locator("#dlg").is_visible())
    shot("07_재설치후_삭제확인")
    pg.click("#dlg button:has-text('허용')"); pg.wait_for_timeout(100)
    check("허용 → 파일 하나만 남음", len(ev("App.gallery")) == 1)

    # ---------- 8. 제스처 내비 최종 화면 ----------
    ev("App.setNav('gesture')"); press(120); pg.wait_for_timeout(1200); shot("08_제스처_촬영중"); press(120); shot("09_제스처_일시정지")

    # ---------- 9. 대기 중 길게 누름 ----------
    press(120); pg.wait_for_timeout(100)  # 일시정지 → 이어찍기 상태 정리 없이 새 앱 상태로
    ev("location.reload()"); pg.wait_for_timeout(300)
    press(900)
    check("대기 중 길게 눌렀다 떼도 촬영 시작(마무리로 오인 안 함)", ev("App.phase") == "Recording")

    pg.screenshot(path=os.path.join(OUT, "00_전체.png"))
    b.close()

ok = sum(r["pass"] for r in results)
print(f"\n결과: {ok}/{len(results)} 통과")
json.dump(results, open(os.path.join(OUT, "results.json"), "w"), ensure_ascii=False, indent=1)
sys.exit(0 if ok == len(results) else 1)
