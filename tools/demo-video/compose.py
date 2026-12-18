#!/usr/bin/env python3
"""record.py가 남긴 조각에 자막을 입혀 한 편의 mp4로 잇는다.

    python3 compose.py --dir video --font NotoSansKR.ttf --out video/location-demo.mp4

- 위에는 단계 자막(한국어/영어 두 줄), 아래에는 "예시 데이터" 안내를 늘 띄운다.
- 조각 사이에 기다린 시간이 있으면 "약 N분 뒤" 화면을 2초 넣는다(편집했음을 숨기지 않는다).
- 세로 720px 폭, 30fps, H.264로 맞춘다. ffmpeg가 PATH에 있어야 한다.
"""
from __future__ import annotations

import argparse
import json
import subprocess
from pathlib import Path

W, H = 720, 1600
NOTE = "예시 데이터(가상의 인물)로 촬영 · Recorded with demo data (fictional people)"


def run(cmd: list[str]) -> None:
    print("+ " + " ".join(cmd), flush=True)
    subprocess.run(cmd, check=True)


def esc(path: Path) -> str:
    return str(path).replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'")


def drawtext(textfile: Path, font: Path, y: str, size: int, enable: str | None = None) -> str:
    parts = [
        f"fontfile='{esc(font)}'",
        f"textfile='{esc(textfile)}'",
        "fontcolor=white",
        f"fontsize={size}",
        "line_spacing=10",
        "box=1",
        "boxcolor=black@0.72",
        "boxborderw=18",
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

    parts: list[Path] = []
    for i, seg in enumerate(segments):
        src = d / seg["file"]
        if not src.exists():
            print(f"조각 없음: {src}")
            continue
        if seg.get("gap_before_min"):
            gap = work / f"gap-{i}.txt"
            gap.write_text(f"약 {seg['gap_before_min']}분 뒤 (앱은 계속 닫혀 있음)\nAbout {seg['gap_before_min']} min later (app still closed)", encoding="utf-8")
            card = work / f"gap-{i}.mp4"
            run([
                "ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", f"color=c=0x1E1E1C:s={W}x{H}:r=30:d=2.5",
                "-vf", drawtext(gap, font, "(h-text_h)/2", 34),
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-r", "30", str(card),
            ])
            parts.append(card)
        filters = [f"scale={W}:{H}:force_original_aspect_ratio=decrease", f"pad={W}:{H}:(ow-iw)/2:(oh-ih)/2:color=0x1E1E1C", "fps=30"]
        for j, cap in enumerate(seg["captions"]):
            tf = work / f"cap-{i}-{j}.txt"
            tf.write_text(cap["text"], encoding="utf-8")
            filters.append(drawtext(tf, font, "110", 26, f"between(t,{cap['start']},{cap['end']})"))
        filters.append(drawtext(note, font, "h-text_h-70", 20))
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
