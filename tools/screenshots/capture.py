#!/usr/bin/env python3
"""에뮬레이터에서 실종자 위젯 화면을 찍는다.

예시 데이터 빌드(중계·키 없이 만든 디버그 APK)를 설치하고, 시작 화면부터 위젯·잠금화면까지
차례로 눌러 가며 PNG로 남긴다. 실제 실종자 사진이 릴리스 페이지에 남지 않도록 예시 데이터만 쓴다.

    python3 capture.py --apk app-debug.apk --out shots

에뮬레이터는 Google 위치 서비스가 대략 위치를 주지 않으므로, 위치 대신 동네를 직접 정하는 길로 가서
'집' 동네를 망원1동으로 정해 예시 인물들이 보이게 한다. 한글 입력은 uiautomator2(pip)로 붙여 넣는다.

adb가 PATH에 있고 에뮬레이터 하나가 켜져 있어야 한다. 한 장이 실패해도 나머지는 계속 찍고,
끝에 찍은 장 수를 알린다. 화면 글자는 실패할 때 로그로 남긴다.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "app.missingwidget"
ACTIVITY = f"{PKG}/.MainActivity"
# 예시 데이터의 인물들이 있는 망원동 (DemoMissingApi)
LAT, LNG = 37.5560, 126.9020
DEMO_NAMES = ("김하늘", "이순자", "박민수")
HOME_DONG = "망원1동"


def adb(*args: str, check: bool = True, timeout: int = 60) -> str:
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    out = r.stdout.decode("utf-8", "replace")
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} 실패: {out}{r.stderr.decode('utf-8', 'replace')}")
    return out


def sh(cmd: str, check: bool = False, timeout: int = 60) -> str:
    return adb("shell", cmd, check=check, timeout=timeout)


def log(msg: str) -> None:
    print(msg, flush=True)


# ---------- 화면 읽기 (uiautomator2) ----------
# adb의 uiautomator dump는 Compose 화면에서 '조용해질 때'를 기다리다 자주 실패해서 uiautomator2를 쓴다.

_DEVICE = None


def dev():
    global _DEVICE
    if _DEVICE is None:
        import uiautomator2 as u2

        _DEVICE = u2.connect()
        _DEVICE.implicitly_wait(3)
    return _DEVICE


def screen_texts() -> str:
    try:
        root = ET.fromstring(dev().dump_hierarchy())
    except Exception as e:  # noqa: BLE001
        return f"(화면을 읽지 못함: {e})"
    return " | ".join(t for n in root.iter("node") for t in (n.get("text", ""), n.get("content-desc", "")) if t)


def selector(text: str, *, exact: bool = False, other_pkg: bool = False, label_only: bool = False):
    kw = {"text": text} if exact else {"textContains": text}
    if other_pkg:  # 앱이 아닌 창 (런처의 위젯 추가 창 등)
        kw["packageNameMatches"] = r"^(?!app\.missingwidget$).*"
    if label_only:  # 입력칸 글자는 빼고 화면 글자만
        kw["className"] = "android.widget.TextView"
    return dev()(**kw)


def find(texts: tuple[str, ...], **kw):
    for t in texts:
        obj = selector(t, **kw)
        if obj.exists:
            return obj
    return None


def wait_for(texts: tuple[str, ...], timeout: float = 20, **kw):
    end = time.time() + timeout
    while time.time() < end:
        obj = find(texts, **kw)
        if obj is not None:
            return obj
        time.sleep(1)
    raise RuntimeError(f"{texts} 를 찾지 못했습니다. 화면: {screen_texts()[:1500]}")


def tap_text(texts: tuple[str, ...], timeout: float = 20, **kw) -> None:
    wait_for(texts, timeout, **kw).click()
    time.sleep(1)


def tap(x: int, y: int) -> None:
    sh(f"input tap {x} {y}")
    time.sleep(1)


def center(obj) -> tuple[int, int]:
    x, y = obj.center()
    return int(x), int(y)


def type_text(text: str) -> None:
    """입력칸에 한글을 넣는다. adb input text는 한글을 못 넣어서 붙여 넣기를 쓴다."""
    d = dev()
    field = d(className="android.widget.EditText")
    field.click()
    time.sleep(1)
    d.send_keys(text)
    time.sleep(1)
    if text not in (field.get_text() or ""):
        field.set_text(text)
    time.sleep(2)


def size() -> tuple[int, int]:
    m = re.search(r"(\d+)x(\d+)", sh("wm size"))
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)


# ---------- 기기 준비 ----------

def wait_boot(timeout: float = 240) -> None:
    end = time.time() + timeout
    while time.time() < end:
        if sh("getprop sys.boot_completed").strip() == "1" and "package:" in sh("pm path android"):
            return
        time.sleep(3)
    raise RuntimeError("에뮬레이터가 다시 켜지지 않았습니다")


def korean_system() -> None:
    """시스템 글자(위젯 추가 창, 잠금화면)를 한국어·서울 시간으로 맞춘다. 안 되면 그대로 간다."""
    if sh("getprop persist.sys.locale").strip() == "ko-KR":
        return
    adb("root", check=False)
    time.sleep(3)
    adb("wait-for-device", timeout=120)
    sh("setprop persist.sys.locale ko-KR; setprop persist.sys.timezone Asia/Seoul")
    sh("setprop ctl.restart zygote")  # 언어는 프레임워크를 다시 띄워야 바뀐다
    time.sleep(15)
    wait_boot()
    time.sleep(20)  # 런처가 다 뜰 때까지
    log(f"시스템 언어: {sh('getprop persist.sys.locale').strip()}, 시간대: {sh('getprop persist.sys.timezone').strip()}")


def prepare(apk: str) -> None:
    adb("wait-for-device", timeout=120)
    wait_boot()
    korean_system()
    sh("cmd alarm set-timezone Asia/Seoul")
    log(f"시간대: {sh('getprop persist.sys.timezone').strip()}")
    for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        sh(f"settings put global {key} 0")
    sh("svc power stayon true")
    sh("settings put system screen_off_timeout 1800000")
    sh("settings put secure location_mode 3")
    # 잠금화면 큰 시계가 카드 한가운데를 가리지 않게 작은 시계로 둔다.
    sh("settings put secure lockscreen_use_double_line_clock 0")
    sh("input keyevent KEYCODE_WAKEUP")
    sh("wm dismiss-keyguard")
    geo()
    # 상태 표시줄을 깔끔하게 (시계 09:30, 배터리 가득, 알림 숨김)
    sh("settings put global sysui_demo_allowed 1")
    for extra in (
        "-e command enter",
        "-e command clock -e hhmm 0930",
        "-e command battery -e level 100 -e plugged false",
        "-e command network -e wifi show -e level 4 -e fully true",
        "-e command network -e mobile show -e datatype none -e level 4",
        "-e command notifications -e visible false",
    ):
        sh(f"am broadcast -a com.android.systemui.demo {extra}")
    adb("install", "-r", "-g", apk, timeout=180)
    for perm in ("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "POST_NOTIFICATIONS"):
        sh(f"pm grant {PKG} android.permission.{perm}")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    log(f"uiautomator2 연결: {dev().info.get('productName')}")


def geo() -> None:
    adb("emu", "geo", "fix", str(LNG), str(LAT), check=False)


# ---------- 찍기 ----------

class Shooter:
    def __init__(self, out: Path):
        self.out = out
        self.done: list[str] = []
        self.failed: list[str] = []
        out.mkdir(parents=True, exist_ok=True)

    def shot(self, name: str) -> None:
        time.sleep(1.5)
        r = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60)
        if r.returncode != 0 or not r.stdout.startswith(b"\x89PNG"):
            raise RuntimeError(f"{name} 화면을 찍지 못했습니다")
        (self.out / f"{name}.png").write_bytes(r.stdout)
        self.done.append(name)
        log(f"찍음: {name}")

    def step(self, title: str, fn) -> None:
        log(f"== {title}")
        try:
            fn()
        except Exception as e:  # 한 장이 실패해도 나머지는 찍는다
            self.failed.append(title)
            log(f"::warning::{title} 실패: {e}")
            state = subprocess.run(["adb", "get-state"], capture_output=True, text=True, timeout=20)
            log(f"기기 상태: {(state.stdout or state.stderr).strip()}")
            top = [l.strip() for l in sh("dumpsys activity activities").splitlines() if "ResumedActivity" in l]
            log(f"맨 위 화면: {top[:2]}")
            crash = sh("logcat -d -b crash").strip()
            if crash:
                log("앱 오류 기록:\n" + "\n".join(crash.splitlines()[:30]))


def run(out: Path, require_all: bool) -> int:
    s = Shooter(out)
    w, h = size()

    def welcome():
        sh(f"am start -W -n {ACTIVITY}")
        wait_for(("시작하기",), 40)
        s.shot("07-welcome")

    def notice():
        tap_text(("만 14세 이상입니다",))
        tap_text(("시작하기",))
        wait_for(("위치를 이렇게 씁니다",))
        s.shot("08-location-notice")

    def choose_place_instead():
        # 위치 동의 길은 에뮬레이터에서 위치를 기다리느라 오래 멈춰서, 동네를 직접 정하는 길로 간다.
        tap_text(("위치 대신 동네를 직접 정할게요",))
        wait_for(("저장한 동네",), 30)

    def home_place():
        tap_text(("정하기",), exact=True)  # 첫째 줄이 '집'
        wait_for(("동네 정하기",), 15)
        type_text(HOME_DONG)
        tap_text((HOME_DONG,), 20, label_only=True)
        time.sleep(2)
        wait_for((HOME_DONG,), 10)
        s.shot("09-settings")

    def nearby():
        dev().press("back")
        wait_for(DEMO_NAMES, 60)
        time.sleep(3)  # 글자와 사진 자리가 다 그려질 때까지
        s.shot("03-nearby")

    def nearby_next():
        sh(f"input swipe {int(w * 0.85)} {int(h * 0.55)} {int(w * 0.12)} {int(h * 0.55)} 250")
        time.sleep(2)
        s.shot("04-nearby-next")
        sh(f"input swipe {int(w * 0.12)} {int(h * 0.55)} {int(w * 0.85)} {int(h * 0.55)} 250")
        time.sleep(2)

    def widget():
        tap_text(("홈 화면에 위젯을 두면",), 15)
        tap_text(("홈 화면에 추가", "자동으로 추가", "Add to home screen", "Add automatically", "추가", "Add"), 20, other_pkg=True)
        time.sleep(2)
        sh("input keyevent KEYCODE_HOME")
        time.sleep(15)  # 위젯이 처음 그려질 때까지
        s.shot("01-widget")

    def detail():
        sh(f"am start -W -n {ACTIVITY}")
        tap_text(("김하늘",), 20)
        wait_for(("봤어요 · 182에 알리기",), 20)
        time.sleep(2)
        s.shot("05-detail")

    def seen():
        tap_text(("봤어요 · 182에 알리기",), 10)
        wait_for(("182에 이렇게",), 20)
        time.sleep(1)
        s.shot("06-seen")

    def lockscreen():
        for _ in range(3):
            if find(("찾고 있어요",), exact=True):
                break
            dev().press("back")
            time.sleep(1)
        tap_text(("설정",), 20, exact=True)
        n = wait_for(("잠금화면에 근처 카드 띄우기",), 20)
        # 스위치는 같은 줄 오른쪽 끝에 있다
        tap(int(w * 0.85), center(n)[1] + 15)
        time.sleep(25)  # 잠금화면 그림을 만들어 배경으로 넣을 때까지
        sh("locksettings set-disabled false")  # 밀어서 여는 잠금화면을 켠다
        sh("input keyevent KEYCODE_SLEEP")
        time.sleep(3)
        sh("input keyevent KEYCODE_WAKEUP")
        time.sleep(4)
        s.shot("02-lockscreen")

    s.step("시작 화면", welcome)
    s.step("위치 안내", notice)
    s.step("동네 직접 정하기로", choose_place_instead)
    s.step("집 동네 정하기", home_place)
    s.step("근처 실종자", nearby)
    s.step("다음 사람으로 넘기기", nearby_next)
    s.step("홈 화면 위젯", widget)
    s.step("상세", detail)
    s.step("봤어요", seen)
    s.step("잠금화면", lockscreen)

    crash = sh("logcat -d -b crash").strip()
    if crash:
        log("::warning::앱이 한 번 이상 멈췄습니다. 오류 기록:\n" + "\n".join(crash.splitlines()[:30]))

    log(f"찍은 화면 {len(s.done)}장: {', '.join(sorted(s.done))}")
    if s.failed:
        log(f"::warning::못 찍은 화면: {', '.join(s.failed)}")
    if require_all and s.failed:
        return 1
    return 0 if len(s.done) >= 5 else 1


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--apk", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--require-all", action="store_true", help="한 장이라도 못 찍으면 실패로 끝낸다")
    a = p.parse_args()
    prepare(a.apk)
    return run(Path(a.out), a.require_all)


if __name__ == "__main__":
    sys.exit(main())
