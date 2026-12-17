#!/usr/bin/env python3
"""릴리스 설명에 '화면' 칸을 넣거나 바꾼다.

    python3 release_section.py --body body.md --shots shots --base-url URL > new.md

body.md 안의 <!-- screenshots:start --> ~ <!-- screenshots:end --> 사이를 바꾸고, 없으면 맨 위에 넣는다.
이미지 주소는 base-url + 파일 이름이다 (screenshots 브랜치의 특정 커밋을 가리키게 해서 나중에 바뀌지 않게 한다).
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

START = "<!-- screenshots:start -->"
END = "<!-- screenshots:end -->"

CAPTIONS = {
    "01-widget": "홈 화면 위젯",
    "02-lockscreen": "잠금화면 카드",
    "03-nearby": "근처 실종자",
    "04-nearby-next": "옆으로 넘겨 다음 사람",
    "05-detail": "자세히 보기",
    "06-seen": "봤을 때 182 신고 안내",
    "07-welcome": "시작 화면",
    "08-location-notice": "위치 사용 안내",
    "09-settings": "설정",
}
PER_ROW = 3


def section(names: list[str], base_url: str) -> str:
    lines = [
        START,
        "## 화면",
        "",
        "설치하지 않고 둘러볼 수 있게 찍은 화면이에요. **예시 데이터**로 찍어서 실제 실종자가 아니고 사진도 없어요.",
        "실제 앱에서는 경찰청 자료의 이름·사진이 보여요.",
        "",
    ]
    for i in range(0, len(names), PER_ROW):
        row = names[i:i + PER_ROW]
        pad = [""] * (PER_ROW - len(row))
        lines.append("| " + " | ".join([CAPTIONS.get(n, n) for n in row] + pad) + " |")
        lines.append("|" + ":---:|" * PER_ROW)
        imgs = [f'<img src="{base_url}{n}.png" width="240" alt="{CAPTIONS.get(n, n)}">' for n in row]
        lines.append("| " + " | ".join(imgs + pad) + " |")
        lines.append("")
    lines.append(END)
    return "\n".join(lines)


def merge(body: str, new: str) -> str:
    body = body.replace("\r\n", "\n")
    if START in body and END in body:
        head, rest = body.split(START, 1)
        _, tail = rest.split(END, 1)
        return head + new + tail
    return new + "\n\n" + body.lstrip("\n")


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--body", required=True)
    p.add_argument("--shots", required=True)
    p.add_argument("--base-url", required=True)
    a = p.parse_args()
    names = sorted(f.stem for f in Path(a.shots).glob("*.png"))
    if not names:
        print("찍은 화면이 없습니다", file=sys.stderr)
        return 1
    body = Path(a.body).read_text(encoding="utf-8")
    sys.stdout.write(merge(body, section(names, a.base_url)).rstrip("\n") + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
