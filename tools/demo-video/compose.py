#!/usr/bin/env python3
"""record.py가 남긴 조각에 자막을 입혀 한 편의 mp4로 잇는다.

    python3 compose.py --dir video --font NotoSansKR.ttf --out video/location-demo.mp4

- 1080x1920 세로 화면. 폰 화면은 가운데, 단계 자막(한국어/영어)은 그 위 띠에 둬서 앱 화면을 가리지 않는다.
- 맨 앞에 무엇을 보여 주는 영상인지 3초 안내, 아래 띠에는 "예시 데이터" 안내를 늘 띄운다.
- 조각 사이에 기다린 시간이 있으면 "약 N분 뒤" 화면을 넣는다(편집했음을 숨기지 않는다).
- 30fps, H.264. ffmpeg가 PATH에 있어야 한다.
"""
from __future__ import annotations

import argparse
import json
import subprocess
from pathlib import Path

W, H = 1080, 1920
TOP, BOTTOM = 250, 90  # 자막 띠, 안내 띠
BG = "0x1E1E1C"
NOTE = "예시 데이터(가상의 인물)로 촬영 · Recorded with demo data (fictional people)"
INTRO = (
    "실종자 위젯 · 위치 권한 시연\n"
    "Missing Person Widget · location permission demo\n\n"
    "홈 화면 위젯과 잠금화면이 '내 근처' 실종자를 보여 주도록,\n"
    "앱이 닫혀 있을 때도 대략 위치를 씁니다.\n\n"
    "The widget and lock screen show missing-person cases\n"
    "near the user, so the app uses approximate location\n"
    "in the background, even when the app is closed."
)


def run(cmd: list[str]) -> None:
    print("+ " + " ".join(cmd), flush=True)
    subprocess.run(cmd, check=True)


def esc(path: Path) -> str:
    return str(path).replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'")


def drawtext(textfile: Path, font: Path, y: str, size: int, enable: str | None = None, color: str = "white") -> str:
    parts = [
        f"fontfile='{esc(font)}'",
        f"textfile='{esc(textfile)}'",
        f"fontcolor={color}",
        f"fontsize={size}",
        f"line_spacing={size // 2}",
        "x=(w-text_w)/2",
        f"y={y}",
    ]
    if enable:
        parts.append(f"enable='{enable}'")
    return "drawtext=" + ":".join(parts)


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--dir", required=True)
    p.add_argument("--font", required=True)
    p.add_argument("--out", required=True)
    a = p.parse_args()
    d = Path(a.dir)
    font = Path(a.font).resolve()
    segments = json.loads((d / "timeline.json").read_text(encoding="utf-8"))
    work = d / "work"
    work.mkdir(exist_ok=True)
    note = work / "note.txt"
    note.write_text(NOTE, encoding="utf-8")

    def card(name: str, text: str, seconds: float, size: int) -> Path:
        tf = work / f"{name}.txt"
        tf.write_text(text, encoding="utf-8")
        out = work / f"{name}.mp4"
        run([
            "ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"color=c={BG}:s={W}x{H}:r=30:d={seconds}",
            "-vf", ",".join([drawtext(tf, font, "(h-text_h)/2", size), drawtext(note, font, f"h-{BOTTOM}+({BOTTOM}-text_h)/2", 26, color="0xB8B8B0")]),
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-r", "30", str(out),
        ])
        return out

    parts: list[Path] = [card("intro", INTRO, 5, 36)]
    for i, seg in enumerate(segments):
        src = d / seg["file"]
        if not src.exists():
            print(f"조각 없음: {src}")
            continue
        if seg.get("gap_before_min"):
            m = seg["gap_before_min"]
            parts.append(card(f"gap-{i}", f"약 {m}분 뒤 (앱은 계속 닫혀 있음)\nAbout {m} min later (app still closed)", 3, 44))
        phone_h = H - TOP - BOTTOM
        filters = [
            f"scale=-2:{phone_h}",
            f"pad={W}:{H}:(ow-iw)/2:{TOP}:color={BG}",
            "fps=30",
        ]
        for j, cap in enumerate(seg["captions"]):
            tf = work / f"cap-{i}-{j}.txt"
            tf.write_text(cap["text"], encoding="utf-8")
            filters.append(drawtext(tf, font, f"({TOP}-text_h)/2", 34, f"between(t,{cap['start']},{cap['end']})"))
        filters.append(drawtext(note, font, f"h-{BOTTOM}+({BOTTOM}-text_h)/2", 26, color="0xB8B8B0"))
        dst = work / f"seg-{i}.mp4"
        run([
            "ffmpeg", "-y", "-loglevel", "error", "-i", str(src), "-vf", ",".join(filters),
            "-an", "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-pix_fmt", "yuv420p", "-r", "30", str(dst),
        ])
        parts.append(dst)

    if not parts:
        print("이을 조각이 없습니다")
        return 1
    lst = work / "list.txt"
    lst.write_text("".join(f"file '{p.resolve()}'\n" for p in parts), encoding="utf-8")
    run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", str(lst), "-c", "copy", "-movflags", "+faststart", a.out])
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", a.out], capture_output=True, text=True,
    )
    print(f"완성: {a.out} ({probe.stdout.strip()}초)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
