#!/usr/bin/env python3
"""Google Play 백그라운드 위치 선언용 시연 영상을 에뮬레이터에서 녹화한다.

예시 데이터 빌드(가상의 인물)를 권한 없이 설치하고, 실제 사용자와 같은 순서로 화면을 누르며 녹화한다.

  1. 위치를 쓰는 이유 안내(눈에 띄는 공개)와 동의
  2. 시스템의 대략 위치 권한 요청
  3. '항상 허용'(백그라운드 위치) 요청과 설정 화면
  4. 홈 화면에 위젯 추가, 잠금화면 카드 켜기 (처음 위치는 예시 인물들과 먼 강남역이라 '없어요')
  5. 앱을 닫은 채 위치를 망원동으로 옮김 → 위젯과 잠금화면이 그 동네 실종자로 바뀜
  6. 위젯에서 '다음'으로 여러 명 넘기기, 위젯 크기(4×2·4×4·2×2)별 모양
  7. 위젯을 눌러 앱 안의 실종자 정보, 182 안내와 전화 앱 연결, 근처 목록 넘기기
  8. 설정에서 집·직장 동네 정하기

    python3 record.py --apk app-debug.apk --keeper gps-keeper.apk --out video

에뮬레이터는 GPS를 켜 둔 앱이 없으면 Google 위치 서비스가 대략 위치를 만들지 않는다.
실제 폰에서는 기지국·Wi-Fi·다른 앱이 그 역할을 하므로, 녹화할 때는 보조 앱(gps-keeper)이 GPS를 켜 둔다.

녹화 조각(mp4)과 자막 시각(timeline.json)을 --out에 남긴다. 자막을 입혀 한 편으로 잇는 일은 compose.py가 한다.
화면 조작 도구는 tools/screenshots/capture.py의 것을 그대로 쓴다.
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "screenshots"))
import capture as c  # noqa: E402

HOME_DONG = c.HOME_DONG  # 망원1동: 집 (옮겨 간 곳)
WORK_DONG = "역삼1동"  # 강남역 근처: 직장 (처음 있던 곳)
FAR = (37.4979, 127.0276)  # 강남역: 예시 인물(마포구)과 10km 넘게 떨어진 곳
NEAR = (c.LAT, c.LNG)  # 망원동: 예시 인물 김하늘이 있는 곳


def geo(lat: float, lng: float) -> None:
    c.adb("emu", "geo", "fix", str(lng), str(lat), check=False)


class Recorder:
    """adb screenrecord로 조각을 찍는다. 한 조각은 180초를 넘을 수 없다."""

    def __init__(self, out: Path):
        self.out = out
        self.segments: list[dict] = []
        self.proc: subprocess.Popen | None = None
        self.t0 = 0.0

    def start(self, name: str) -> None:
        demo_status_bar()
        c.sh(f"rm -f /sdcard/{name}.mp4")
        self.proc = subprocess.Popen(
            ["adb", "shell", "screenrecord", "--bit-rate", "6000000", "--time-limit", "180", f"/sdcard/{name}.mp4"],
        )
        time.sleep(1.5)  # 녹화가 실제로 시작될 때까지
        self.t0 = time.time()
        self.segments.append({"name": name, "file": f"{name}.mp4", "captions": [], "gap_before_min": 0})
        c.log(f"녹화 시작: {name}")

    def caption(self, text: str) -> None:
        caps = self.segments[-1]["captions"]
        now = round(time.time() - self.t0, 2)
        if caps and caps[-1]["end"] is None:
            caps[-1]["end"] = now
        caps.append({"start": now, "end": None, "text": text})

    def stop(self) -> None:
        if self.proc is None:
            return
        seg = self.segments[-1]
        dur = round(time.time() - self.t0, 2)
        for cap in seg["captions"]:
            if cap["end"] is None:
                cap["end"] = dur
        seg["duration"] = dur
        c.sh("pkill -INT screenrecord")
        if self.proc:
            try:
                self.proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                self.proc.kill()
        time.sleep(3)  # 파일이 닫힐 때까지
        self.proc = None
        c.adb("pull", f"/sdcard/{seg['name']}.mp4", str(self.out / seg["file"]), timeout=120)
        c.log(f"녹화 끝: {seg['name']} ({dur}초)")

    def save(self) -> None:
        (self.out / "timeline.json").write_text(json.dumps(self.segments, ensure_ascii=False, indent=2), encoding="utf-8")


KEEPER_PKG = "app.missingwidget.demo.gpskeeper"


def demo_status_bar() -> None:
    """상태 표시줄을 깔끔하게 (시계 09:30, 배터리 가득, 알림 숨김). 시스템 UI가 다시 뜨면 풀리므로 조각마다 다시 건다."""
    c.sh("settings put global sysui_demo_allowed 1")
    for extra in (
        "-e command enter",
        "-e command clock -e hhmm 0930",
        "-e command battery -e level 100 -e plugged false",
        "-e command network -e wifi show -e level 4 -e fully true",
        "-e command network -e mobile show -e datatype none -e level 4",
        "-e command notifications -e visible false",
    ):
        c.sh(f"am broadcast -a com.android.systemui.demo {extra}")


def keeper_fixes() -> list[str]:
    return [l for l in c.sh("logcat -d -s GpsKeeper").splitlines() if "GpsKeeper" in l]


def start_keeper(apk: str) -> None:
    c.adb("install", "-r", "-g", apk, timeout=180)
    c.sh(f"am start -W -n {KEEPER_PKG}/.StartActivity")
    end = time.time() + 90
    while time.time() < end:
        geo(*FAR)
        if any(" fused " in l for l in keeper_fixes()):
            break
        time.sleep(3)
    lines = keeper_fixes()
    c.log(f"GPS 보조 앱: {len(lines)}줄, 마지막 {lines[-1] if lines else '없음'}")


def prepare(apk: str, keeper: str | None) -> None:
    """capture.prepare와 같되, 권한은 미리 주지 않는다(영상에서 사용자가 직접 허용)."""
    c.adb("wait-for-device", timeout=120)
    c.wait_boot()
    c.korean_system()
    c.sh("cmd alarm set-timezone Asia/Seoul")
    for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        c.sh(f"settings put global {key} 0.5")
    c.sh("svc power stayon true")
    c.sh("settings put system screen_off_timeout 1800000")
    c.sh("settings put secure location_mode 3")
    c.sh("input keyevent KEYCODE_WAKEUP")
    c.sh("locksettings set-disabled false")  # 밀어서 여는 잠금화면 (비밀번호 없음)
    # 앱 설정 화면의 안내대로 잠금화면 시계를 '작게' 둔다(큰 시계는 카드 사진을 가린다).
    c.sh("settings put secure lockscreen_use_double_line_clock 0")
    c.sh("wm dismiss-keyguard")
    demo_status_bar()
    geo(*FAR)
    if keeper:
        start_keeper(keeper)
    c.adb("install", "-r", apk, timeout=180)  # -g 없이: 권한 대화상자가 영상에 나와야 한다
    c.sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    c.log(f"uiautomator2 연결: {c.dev().info.get('productName')}")


def diagnose(title: str) -> None:
    c.log(f"--- 진단: {title}")
    c.log("화면: " + c.screen_texts()[:1500])
    loc = [l for l in c.sh("dumpsys location").splitlines() if "missingwidget" in l or "last location" in l.lower()]
    c.log("dumpsys location:\n" + "\n".join(loc[:30]))
    c.log("권한: " + " ".join(l.strip() for l in c.sh(f"dumpsys package {c.PKG}").splitlines() if "LOCATION" in l)[:800])
    fixes = keeper_fixes()
    c.log(f"GPS 보조 앱: {len(fixes)}줄, 마지막 {fixes[-3:] if fixes else '없음'}")
    app = c.sh(f"logcat -d --pid=$(pidof {c.PKG})").splitlines() if c.sh(f"pidof {c.PKG}").strip() else []
    c.log("앱 로그(끝):\n" + "\n".join(app[-25:]))
    crash = c.sh("logcat -d -b crash").strip()
    if crash:
        c.log("앱 오류:\n" + "\n".join(crash.splitlines()[:30]))


def lock_and_wake() -> None:
    """화면을 껐다 켜서 잠금화면을 띄운다(밀어서 여는 잠금)."""
    c.sh("input keyevent KEYCODE_SLEEP")
    time.sleep(3)
    c.sh("input keyevent KEYCODE_WAKEUP")
    time.sleep(2)


def unlock() -> None:
    """잠금화면을 걷고 홈 화면으로. dismiss-keyguard가 안 먹을 때를 대비해 위로 밀고, 서랍이 열렸으면 홈으로 닫는다."""
    w, h = c.size()
    c.sh("input keyevent KEYCODE_WAKEUP")
    c.sh("wm dismiss-keyguard")
    time.sleep(1.5)
    c.sh(f"input swipe {w // 2} {int(h * 0.85)} {w // 2} {int(h * 0.25)} 300")
    time.sleep(1.5)
    c.sh("input keyevent KEYCODE_HOME")
    time.sleep(2)


def widget_texts() -> str:
    try:
        root = ET.fromstring(c.dev().dump_hierarchy())
    except Exception:  # noqa: BLE001
        return ""
    return " | ".join(t for n in root.iter("node") if n.get("package") == c.PKG for t in (n.get("text", ""),) if t)


def show_widget_page() -> bool:
    """위젯은 홈 화면 둘째 쪽에 놓인다. 런처가 다시 뜨면 첫 쪽으로 돌아가므로, 위젯이 안 보이면 쪽을 넘겨 찾는다."""
    if widget_bounds():
        return True
    w, h = c.size()
    c.sh("input keyevent KEYCODE_WAKEUP")
    c.sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    for _ in range(3):
        if widget_bounds():
            return True
        c.sh(f"input swipe {int(w * 0.85)} {int(h * 0.5)} {int(w * 0.15)} {int(h * 0.5)} 250")
        time.sleep(2)
    return widget_bounds() is not None


def widget_shows(names: tuple[str, ...]) -> bool:
    show_widget_page()
    texts = widget_texts()
    return any(n in texts for n in names)


def back_to_nearby() -> None:
    for _ in range(3):
        if c.find(("찾고 있어요",), exact=True):
            return
        c.dev().press("back")
        time.sleep(1.5)
    if not c.find(("찾고 있어요",), exact=True):
        # 위젯에서 바로 연 상세 화면은 아래에 첫 화면이 없다. 앱 첫 화면을 새로 연다.
        c.sh(f"am start -W --activity-clear-task -n {c.ACTIVITY}")
    c.wait_for(("찾고 있어요",), 20, exact=True)


def widget_bounds() -> tuple[int, int, int, int] | None:
    """홈 화면에서 위젯 글자·그림이 차지한 영역 (앱 패키지 이름을 단 노드를 모두 합친 것)."""
    try:
        root = ET.fromstring(c.dev().dump_hierarchy())
    except Exception:  # noqa: BLE001
        return None
    boxes = []
    for n in root.iter("node"):
        if n.get("package") == c.PKG:
            b = [int(v) for v in re.findall(r"-?\d+", n.get("bounds", ""))]
            if len(b) == 4 and b[2] > b[0] and b[3] > b[1]:
                boxes.append(b)
    if not boxes:
        return None
    return min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes)


def resize_widget(cols: int, rows: int, cell_w: float, cell_h: float) -> bool:
    """위젯을 길게 눌러 크기 조절 틀을 띄우고, 아래·오른쪽 손잡이를 끌어 칸 수만큼 늘리거나 줄인다."""
    before = widget_bounds()
    if not before:
        return False
    x1, y1, x2, y2 = before
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    d = c.dev()
    d.long_click(cx, cy, 1.2)
    time.sleep(2)
    if rows:
        d.drag(cx, y2 - 12, cx, int(y2 - 12 + rows * cell_h), 0.8)
        time.sleep(1.5)
    if cols:
        d.drag(x2 - 12, cy, int(x2 - 12 + cols * cell_w), cy, 0.8)
        time.sleep(1.5)
    c.sh("input keyevent KEYCODE_HOME")  # 크기 조절 틀 닫기
    time.sleep(4)
    after = widget_bounds()
    c.log(f"위젯 크기 바꾸기 {cols:+d}열 {rows:+d}행: {before} → {after}")
    return after is not None and after != before


def in_app(r: Recorder) -> None:
    """위젯 넘기기·크기별 모양, 앱 안의 실종자 정보와 182 연결, 집·직장 동네 정하기."""
    w, h = c.size()

    # ---- 5조각: 위젯에서 여러 명 넘기기, 크기별 모양 ----
    r.start("05-widget")
    r.caption("근처에 여러 명이면 '다음'으로 넘겨 봄\nTap 'Next' to see the other nearby cases")
    time.sleep(2)
    for _ in range(3):
        c.tap_text(("다음",), 10, exact=True)
        time.sleep(3)
    base = widget_bounds()
    cell_w = w / 4
    cell_h = ((base[3] - base[1]) / 2 + 40) if base else h / 7
    r.caption("위젯 크기 4×4: 사진을 크게, 정보를 더 자세히\n4×4 widget: larger photo and more detail")
    if not resize_widget(0, 2, cell_w, cell_h):
        c.log("::warning::4×4로 바꾸지 못함")
    time.sleep(4)
    r.caption("위젯 크기 2×2: 이름과 나이만 짧게\n2×2 widget: name and age only")
    if not resize_widget(-2, -2, cell_w, cell_h):
        c.log("::warning::2×2로 바꾸지 못함")
    time.sleep(4)
    r.stop()

    # ---- 6조각: 앱 안의 실종자 정보, 182 연결, 근처 목록 넘기기 ----
    r.start("06-in-app")
    r.caption("위젯을 누르면 앱에서 자세한 정보를 봄\nTap the widget to see the case in the app")
    time.sleep(2)
    c.tap_text(c.DEMO_NAMES, 20)
    c.wait_for(("봤어요 · 182에 알리기",), 30)
    time.sleep(4)
    r.caption("인상착의·옷차림·마지막으로 본 곳\nDescription, clothing and last-seen place")
    c.sh(f"input swipe {w // 2} {int(h * 0.75)} {w // 2} {int(h * 0.35)} 800")
    time.sleep(5)
    r.caption("봤다면 '182에 알리기': 신고할 때 말할 내용을 정리해 줌\n'I saw them' shows what to tell the 182 police hotline")
    c.tap_text(("봤어요 · 182에 알리기",), 10)
    c.wait_for(("182에 이렇게",), 20)
    time.sleep(6)
    r.caption("'182 전화 열기': 전화 앱에 182만 입력됨, 통화는 사용자가 직접\n'Open 182 call': dialer opens with 182, user places the call")
    c.tap_text(("182 전화 열기",), 10)
    time.sleep(6)
    c.sh(f"am start -W --activity-clear-task -n {c.ACTIVITY}")  # 전화 앱에서 바로 앱 첫 화면으로
    time.sleep(2)
    back_to_nearby()
    r.caption("앱에서도 옆으로 넘겨 근처 실종자를 차례로 봄\nSwipe to see each nearby case in the app")
    time.sleep(3)
    for _ in range(2):
        c.sh(f"input swipe {int(w * 0.85)} {int(h * 0.55)} {int(w * 0.12)} {int(h * 0.55)} 250")
        time.sleep(3)
    r.stop()

    # ---- 7조각: 설정에서 집·직장 동네 ----
    r.start("07-places")
    c.tap_text(("설정",), 20, exact=True)
    c.wait_for(("저장한 동네",), 20)
    r.caption("위치를 쓰지 않는 '저장한 동네만' 보기도 고를 수 있음\nUsers can choose saved places only (no location)")
    time.sleep(6)
    r.caption("집·직장 동네 정하기\nSave home and work neighborhoods")
    for slot, dong in (("집", HOME_DONG), ("직장", WORK_DONG)):
        c.tap_text(("정하기",), 15, exact=True)  # 아직 정하지 않은 첫 줄
        c.wait_for((f"{slot} 동네 정하기",), 15)
        c.type_text(dong)
        c.tap_text((dong,), 20, label_only=True)
        time.sleep(2)
        c.wait_for((dong,), 10)
    time.sleep(2)
    r.caption("위치를 쓸 수 없을 때는 저장한 동네 주변을 보여 줌\nSaved places are used when location is unavailable")
    time.sleep(6)
    r.stop()


def run(out: Path, wait_minutes: int) -> int:
    out.mkdir(parents=True, exist_ok=True)
    r = Recorder(out)
    ok = True
    try:
        # ---- 1조각: 처음 실행부터 권한까지 ----
        r.start("01-onboarding")
        c.sh(f"am start -W -n {c.ACTIVITY}")
        c.wait_for(("시작하기",), 40)
        r.caption("앱 처음 실행\nFirst launch")
        time.sleep(2)
        c.tap_text(("만 14세 이상입니다",))
        c.tap_text(("시작하기",))
        c.wait_for(("위치를 이렇게 씁니다",))
        r.caption("권한을 묻기 전에 위치를 쓰는 이유부터 안내\nProminent disclosure before any permission request")
        time.sleep(6)
        c.tap_text(("[필수] 위치기반서비스 이용약관",))
        c.tap_text(("[필수] 개인위치정보 수집·이용 동의",))
        time.sleep(1)
        c.tap_text(("동의하고 위치 허용하기",))
        r.caption("대략 위치 권한 요청 (정밀 위치는 묻지 않음)\nRuntime prompt: approximate location only")
        btn = c.wait_for(("앱 사용 중에만 허용", "While using the app"), 20)
        time.sleep(3)
        btn.click()
        c.wait_for(("마지막으로 '항상 허용'",), 20)
        r.caption("앱을 닫아도 위젯이 바뀌도록 '항상 허용'을 따로 요청\nAsks for 'Allow all the time' so the widget can update")
        time.sleep(5)
        c.tap_text(("'항상 허용' 고르러 가기",))
        always = c.wait_for(("항상 허용", "Allow all the time"), 20, exact=True)
        r.caption("설정에서 사용자가 직접 '항상 허용'을 고름\nUser picks 'Allow all the time' in system settings")
        time.sleep(3)
        always.click()
        time.sleep(3)
        c.dev().press("back")
        c.wait_for(("근처에서 찾고 있는 사람이 없어요", "기준 위치가 없어요"), 60)
        time.sleep(1)
        r.caption("지금 위치(강남역) 근처에는 실종 신고 없음\nNo cases near the current location")
        time.sleep(4)
        if c.find(("기준 위치가 없어요",)):
            diagnose("앱이 아직 위치를 받지 못함")
        # ---- 위젯 추가 ----
        c.tap_text(("홈 화면에 위젯을 두면",), 20)
        r.caption("홈 화면에 위젯 추가\nUser adds the home-screen widget")
        c.tap_text(("홈 화면에 추가", "자동으로 추가", "Add to home screen", "Add automatically", "추가", "Add"), 20, other_pkg=True)
        time.sleep(2)
        # ---- 잠금화면 카드 켜기 (선택 기능) ----
        c.tap_text(("설정",), 20, exact=True)
        row = c.wait_for(("잠금화면에 근처 카드 띄우기",), 20)
        r.caption("설정에서 잠금화면 카드도 켬 (선택)\nUser also turns on the lock-screen card (optional)")
        time.sleep(3)
        w, _ = c.size()
        c.tap(int(w * 0.85), c.center(row)[1] + 15)  # 스위치는 같은 줄 오른쪽 끝
        time.sleep(4)
        c.sh("input keyevent KEYCODE_HOME")
        time.sleep(6)
        r.caption("앱을 닫음 · 위젯은 '근처에 없음'\nApp closed · widget shows no nearby cases")
        time.sleep(5)
        r.stop()

        lock_and_wake()
        r.start("01b-lock-before")
        r.caption("잠금화면에도 아직 카드 없음\nLock screen: no card yet")
        time.sleep(5)
        r.stop()
        unlock()

        # ---- 2조각: 앱을 닫은 채 이동 ----
        show_widget_page()
        r.start("02-move")
        r.caption("앱을 열지 않은 채 1km 넘게 이동 (강남역 → 망원동)\nApp stays closed while the user moves (>1 km)")
        time.sleep(3)
        geo(*NEAR)
        moved_at = time.time()
        time.sleep(9)
        r.stop()

        # ---- 기다리기: 시스템이 위치를 넘겨줄 때까지 (앱은 계속 닫혀 있음) ----
        end = moved_at + wait_minutes * 60
        last_note = 0.0
        changed = False
        while time.time() < end:
            geo(*NEAR)
            if widget_shows(c.DEMO_NAMES):
                changed = True
                break
            if time.time() - last_note > 300:
                last_note = time.time()
                c.log(f"기다리는 중: 이동 뒤 {round((time.time() - moved_at) / 60, 1)}분, 위젯: {widget_texts()[:200] or '(안 보임)'}")
            time.sleep(10)
        if not changed:
            diagnose("위젯이 바뀌지 않음")
            ok = False
        else:
            waited = (time.time() - moved_at) / 60
            c.log(f"위젯이 바뀜: 이동 뒤 {waited:.1f}분")
            show_widget_page()
            r.start("03-updated")
            r.segments[-1]["gap_before_min"] = max(1, round(waited))
            r.caption("백그라운드 위치로 위젯이 새 동네 실종자로 바뀜\nWidget updates in the background with nearby cases")
            time.sleep(9)
            r.stop()
            time.sleep(10)  # 잠금화면 그림을 만들어 넣을 때까지
            lock_and_wake()
            r.start("04-lock-after")
            r.caption("잠금화면에도 근처 실종자 카드가 뜸\nLock screen shows the nearby case too")
            time.sleep(8)
            r.stop()
            unlock()
            show_widget_page()
            time.sleep(2)
            try:
                in_app(r)
            except Exception as e:  # noqa: BLE001  앱 안 장면이 실패해도 위치 시연 영상은 남긴다
                c.log(f"::warning::앱 안 장면 실패: {e}")
                diagnose("앱 안 장면")
                r.stop()
    except Exception as e:  # noqa: BLE001
        ok = False
        c.log(f"::error::녹화 중 실패: {e}")
        diagnose("실패 지점")
        try:
            r.stop()
        except Exception as e2:  # noqa: BLE001
            c.log(f"녹화 멈추기 실패: {e2}")
    r.save()
    return 0 if ok else 1


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--apk", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--keeper", help="GPS 보조 앱 APK (tools/demo-video/gps-keeper)")
    p.add_argument("--wait-minutes", type=int, default=40, help="위치를 옮긴 뒤 위젯이 바뀔 때까지 기다릴 최대 시간")
    a = p.parse_args()
    prepare(a.apk, a.keeper)
    return run(Path(a.out), a.wait_minutes)


if __name__ == "__main__":
    sys.exit(main())
