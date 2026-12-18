#!/usr/bin/env python3
"""Google Play 백그라운드 위치 선언용 시연 영상을 에뮬레이터에서 녹화한다.

예시 데이터 빌드(가상의 인물)를 권한 없이 설치하고, 실제 사용자와 같은 순서로 화면을 누르며 녹화한다.

  1. 위치를 쓰는 이유 안내(눈에 띄는 공개)와 동의
  2. 시스템의 대략 위치 권한 요청
  3. '항상 허용'(백그라운드 위치) 요청과 설정 화면
  4. 홈 화면에 위젯 추가 (처음 위치는 예시 인물들과 먼 강남역이라 '없어요')
  5. 앱을 닫은 채 위치를 망원동으로 옮김 → 위젯이 그 동네 실종자로 바뀜

    python3 record.py --apk app-debug.apk --keeper gps-keeper.apk --out video

에뮬레이터는 GPS를 켜 둔 앱이 없으면 Google 위치 서비스가 대략 위치를 만들지 않는다.
실제 폰에서는 기지국·Wi-Fi·다른 앱이 그 역할을 하므로, 녹화할 때는 보조 앱(gps-keeper)이 GPS를 켜 둔다.

녹화 조각(mp4)과 자막 시각(timeline.json)을 --out에 남긴다. 자막을 입혀 한 편으로 잇는 일은 compose.py가 한다.
화면 조작 도구는 tools/screenshots/capture.py의 것을 그대로 쓴다.
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "screenshots"))
import capture as c  # noqa: E402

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
        c.adb("pull", f"/sdcard/{seg['name']}.mp4", str(self.out / seg["file"]), timeout=120)
        c.log(f"녹화 끝: {seg['name']} ({dur}초)")

    def save(self) -> None:
        (self.out / "timeline.json").write_text(json.dumps(self.segments, ensure_ascii=False, indent=2), encoding="utf-8")


KEEPER_PKG = "app.missingwidget.demo.gpskeeper"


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
    c.sh("wm dismiss-keyguard")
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


def widget_shows(names: tuple[str, ...]) -> bool:
    return c.find(names, other_pkg=True) is not None


def run(out: Path, wait_minutes: int) -> int:
    out.mkdir(parents=True, exist_ok=True)
    r = Recorder(out)
    ok = True
    try:
        # ---- 1조각: 처음 실행부터 권한까지 ----
        r.start("01-onboarding")
        c.sh(f"am start -W -n {c.ACTIVITY}")
        c.wait_for(("시작하기",), 40)
        r.caption("앱 처음 실행 · First launch")
        time.sleep(2)
        c.tap_text(("만 14세 이상입니다",))
        c.tap_text(("시작하기",))
        c.wait_for(("위치를 이렇게 씁니다",))
        r.caption("위치를 쓰는 이유를 먼저 알림 (백그라운드 사용 포함)\nProminent disclosure before any permission request")
        time.sleep(6)
        c.tap_text(("[필수] 위치기반서비스 이용약관",))
        c.tap_text(("[필수] 개인위치정보 수집·이용 동의",))
        time.sleep(1)
        c.tap_text(("동의하고 위치 허용하기",))
        r.caption("대략 위치 권한 요청 (정밀 위치는 요청하지 않음)\nRuntime permission: approximate location only")
        btn = c.wait_for(("앱 사용 중에만 허용", "While using the app"), 20)
        time.sleep(3)
        btn.click()
        c.wait_for(("마지막으로 '항상 허용'",), 20)
        r.caption("위젯·잠금화면 갱신을 위해 '항상 허용'을 따로 요청\nWhy 'Allow all the time' is needed: widget updates while app is closed")
        time.sleep(5)
        c.tap_text(("'항상 허용' 고르러 가기",))
        always = c.wait_for(("항상 허용", "Allow all the time"), 20, exact=True)
        r.caption("시스템 설정에서 사용자가 '항상 허용'을 고름\nUser selects 'Allow all the time' in system settings")
        time.sleep(3)
        always.click()
        time.sleep(3)
        c.dev().press("back")
        c.wait_for(("찾고 있어요", "근처에서 찾고 있는 사람이 없어요", "기준 위치가 없어요", "홈 화면에 위젯을 두면"), 60)
        r.caption("지금 위치(강남역) 근처에는 실종 신고가 없음 · 예시 데이터\nNo cases near the current location (demo data)")
        time.sleep(4)
        if c.find(("기준 위치가 없어요",)):
            diagnose("앱이 아직 위치를 받지 못함")
        # ---- 위젯 추가 ----
        c.tap_text(("홈 화면에 위젯을 두면",), 20)
        r.caption("홈 화면에 위젯 추가\nAdd the home-screen widget")
        c.tap_text(("홈 화면에 추가", "자동으로 추가", "Add to home screen", "Add automatically", "추가", "Add"), 20, other_pkg=True)
        time.sleep(2)
        c.sh("input keyevent KEYCODE_HOME")
        time.sleep(8)
        r.caption("앱은 닫혀 있고, 위젯은 '근처에 없음'\nApp closed; widget shows no nearby cases")
        time.sleep(5)
        r.stop()

        # ---- 2조각: 앱을 닫은 채 이동 ----
        r.start("02-move")
        r.caption("앱을 연 적 없이 1km 넘게 이동 (강남역 → 망원동)\nApp stays closed while the user moves >1 km")
        time.sleep(3)
        geo(*NEAR)
        moved_at = time.time()
        changed = False
        while time.time() - r.t0 < 165:
            geo(*NEAR)
            if widget_shows(c.DEMO_NAMES):
                changed = True
                break
            time.sleep(5)
        if changed:
            r.caption("백그라운드 위치로 위젯이 새 동네 실종자로 바뀜\nWidget updated in the background with nearby cases")
            time.sleep(8)
            r.stop()
        else:
            r.stop()
            c.log("3분 안에 위젯이 바뀌지 않아 더 기다립니다")
            end = time.time() + wait_minutes * 60
            while time.time() < end:
                geo(*NEAR)
                if widget_shows(c.DEMO_NAMES):
                    changed = True
                    break
                time.sleep(15)
            if not changed:
                diagnose("위젯이 바뀌지 않음")
                ok = False
            else:
                minutes = max(1, round((time.time() - moved_at) / 60))
                r.start("03-updated")
                r.segments[-1]["gap_before_min"] = minutes
                r.caption("백그라운드 위치로 위젯이 새 동네 실종자로 바뀜\nWidget updated in the background with nearby cases")
                time.sleep(8)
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
