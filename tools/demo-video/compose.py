#!/usr/bin/env python3
"""record.py가 남긴 조각에 자막을 입혀 한 편의 mp4로 잇는다.

    python3 compose.py --dir video --font NotoSansKR-Medium.otf --out video/location-demo.mp4

- 1080x1920 세로 화면. 폰 화면은 가운데, 단계 자막(한국어/영어)은 그 위 띠에 둬서 앱 화면을 가리지 않는다.
- 맨 앞에 무엇을 보여 주는 영상인지 안내, 아래 띠에는 "예시 데이터" 안내를 늘 띄운다.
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
INTRO = [
    "실종자 위젯 · 위치 권한 시연",
    "Missing Person Widget · location permission demo",
    "",
    "홈 화면 위젯과 잠금화면이 '내 근처' 실종자를 보여 주도록,",
    "앱이 닫혀 있을 때도 대략 위치를 씁니다.",
    "",
    "The widget and lock screen show missing-person cases",
    "near the user, so the app uses approximate location",
    "in the background, even when the app is closed.",
]


def run(cmd: list[str]) -> None:
    print("+ " + " ".join(cmd), flush=True)
    subprocess.run(cmd, check=True)


def esc(path: Path) -> str:
    return str(path).replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'")


class Text:
    """글자는 한 줄씩 그린다. 여러 줄을 한 번에 넘기면 ffmpeg 판에 따라 줄바꿈이 네모로 찍힌다."""

    def __init__(self, work: Path, font: Path):
        self.work = work
        self.font = font
        self.n = 0

    def line(self, text: str, y: float, size: int, enable: str | None = None, color: str = "white") -> str:
        self.n += 1
        tf = self.work / f"t{self.n}.txt"
        tf.write_text(text, encoding="utf-8")
        parts = [
            f"fontfile='{esc(self.font)}'",
            f"textfile='{esc(tf)}'",
            f"fontcolor={color}",
            f"fontsize={size}",
            "x=(w-text_w)/2",
            f"y={round(y)}",
        ]
        if enable:
            parts.append(f"enable='{enable}'")
        return "drawtext=" + ":".join(parts)

    def block(self, lines: list[str], center_y: float, size: int, enable: str | None = None) -> list[str]:
        step = size * 1.6
        top = center_y - (len(lines) * step) / 2 + (step - size) / 2
        return [self.line(t, top + i * step, size, enable) for i, t in enumerate(lines) if t.strip()]

    def note(self) -> str:
        return self.line(NOTE, H - BOTTOM + (BOTTOM - 26) / 2, 26, color="0xB8B8B0")


def encode(args: list[str], filters: list[str], dst: Path) -> Path:
    run([
        "ffmpeg", "-y", "-loglevel", "error", *args, "-vf", ",".join(filters),
        "-an", "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-pix_fmt", "yuv420p", "-r", "30", str(dst),
    ])
    return dst


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--dir", required=True)
    p.add_argument("--font", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--skip", nargs="*", default=[], help="빼고 이을 조각 이름 앞부분 (예: 05 06)")
    p.add_argument("--speed", type=float, default=1.0, help="녹화 조각 재생 배속 (안내 화면은 그대로)")
    p.add_argument("--intro-seconds", type=float, default=6)
    a = p.parse_args()
    d = Path(a.dir)
    segments = json.loads((d / "timeline.json").read_text(encoding="utf-8"))
    work = d / f"work-{Path(a.out).stem}"
    work.mkdir(exist_ok=True)
    sp = a.speed
    tx = Text(work, Path(a.font).resolve())

    def card(name: str, lines: list[str], seconds: float, size: int) -> Path:
        color = ["-f", "lavfi", "-i", f"color=c={BG}:s={W}x{H}:r=30:d={seconds}"]
        return encode(color, [*tx.block(lines, H / 2, size), tx.note(), "setsar=1"], work / f"{name}.mp4")

    parts = [card("intro", INTRO, a.intro_seconds, 36)]
    for i, seg in enumerate(segments):
        if any(seg["name"].startswith(x) for x in a.skip):
            continue
        src = d / seg["file"]
        if not src.exists():
            print(f"조각 없음: {src}")
            continue
        if seg.get("gap_before_min"):
            m = seg["gap_before_min"]
            parts.append(card(f"gap-{i}", [f"약 {m}분 뒤 (앱은 계속 닫혀 있음)", f"About {m} min later (app still closed)"], 3, 44))
        # 화면이 멈춰 있으면 screenrecord는 프레임을 한두 장만 남긴다(길이 0인 파일도 나온다).
        # 녹화한 길이만큼의 바탕 위에 폰 화면을 얹고, 끝난 뒤에는 마지막 장면을 그대로 둔다.
        dur = float(seg["duration"]) / sp
        graph = [
            f"[1:v]setpts=(PTS-STARTPTS)/{sp},scale=-2:{H - TOP - BOTTOM},setsar=1[phone]",
            f"[0:v][phone]overlay=x=(W-w)/2:y={TOP}:eof_action=repeat:shortest=0",
        ]
        texts: list[str] = []
        for cap in seg["captions"]:
            texts += tx.block(cap["text"].splitlines(), TOP / 2, 34, f"gte(t,{cap['start'] / sp:.2f})*lt(t,{cap['end'] / sp:.2f})")
        texts += [tx.note(), "setsar=1"]
        dst = work / f"seg-{i}.mp4"
        run([
            "ffmpeg", "-y", "-loglevel", "error",
            "-f", "lavfi", "-i", f"color=c={BG}:s={W}x{H}:r=30:d={dur:.2f}", "-i", str(src),
            "-filter_complex", ";".join(graph) + "," + ",".join(texts) + "[v]", "-map", "[v]",
            "-an", "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-pix_fmt", "yuv420p", "-r", "30", str(dst),
        ])
        parts.append(dst)

    # 조각마다 인코딩 설정이 조금씩 달라 그대로 붙이면 일부가 빠진다. concat 필터로 다시 인코딩한다.
    inputs = [x for part in parts for x in ("-i", str(part))]
    graph = "".join(f"[{k}:v]" for k in range(len(parts))) + f"concat=n={len(parts)}:v=1:a=0[v]"
    run([
        "ffmpeg", "-y", "-loglevel", "error", *inputs, "-filter_complex", graph, "-map", "[v]",
        "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-pix_fmt", "yuv420p", "-r", "30", "-movflags", "+faststart", a.out,
    ])
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", a.out], capture_output=True, text=True,
    )
    expected = sum(float(subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(x)], capture_output=True, text=True,
    ).stdout.strip() or 0) for x in parts)
    print(f"완성: {a.out} ({probe.stdout.strip()}초, 조각 합 {expected:.1f}초)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
