#!/usr/bin/env python3
"""경찰청 안전Dream 실종 자료를 받아 앱이 읽는 파일 하나(v1/latest.json)로 만든다.

GitHub Actions(.github/workflows/relay.yml)가 30분마다 돌리고, 결과를 GitHub Pages에 올린다.
배포판 앱은 안전Dream 대신 이 파일을 받으므로 앱 안에 인증키가 들어가지 않는다.

- 인증키는 환경 변수(SAFE182_ESNTL_ID, SAFE182_AUTH_KEY)에서만 읽고, 로그나 파일에 쓰지 않는다.
- 받는 범위는 앱의 직접 받기와 같다: 최근 1년 실종 + 최근 7일 실종경보, 각 최대 1,000건(100건씩 10쪽).
  30분마다 돌면 하루 48번이고, 쪽이 짧으면 일찍 멈추므로 하루 호출은 많아야 48 × 11 = 528번 남짓이다.
- 앱이 화면에 쓰는 항목만 남긴다(APP_FIELDS). 나머지 항목과 안전Dream의 오류 원문은 올리지 않는다.
- 응답 모양(result, totalCount, list)은 경찰청과 같게 두어 앱이 같은 해석기로 읽는다.
  사진이 응답 안에 글(base64)로 들어 있으면 파일로 떼어 내고 그 주소를 넣는다(받는 양을 줄이려고).
- 목록이 없는 응답, 총건수보다 적게 받은 목록, 같은 쪽 반복을 "0건"이나 "다 받음"으로 처리하지 않는다
  (외부 검토 R01~R10). 끝까지 받지 못했으면 "incomplete"에 이유를 적고, 앱은 "일부만 확인"으로 보인다.
- 실종 목록 받기에 실패하면 0이 아닌 값으로 끝나 새로 올리지 않는다. 앞서 올린 자료가 그대로 남고,
  6시간이 지나면 앱이 "확인 지연"으로 바꾼다.
"""
from __future__ import annotations

import argparse
import base64
import binascii
import datetime as dt
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable

MISSING_URL = "https://www.safe182.go.kr/api/lcm/findChildList.do"
ALERT_URL = "https://www.safe182.go.kr/api/lcm/amberList.do"
PAGE_SIZE = 100
MAX_PAGES = 10
MISSING_WINDOW_DAYS = 365
ALERT_WINDOW_DAYS = 7
KST = dt.timezone(dt.timedelta(hours=9))
FORMAT_VERSION = 1

# 앱(core/data .../direct/Safe182Parser.kt)이 읽는 항목. 이 밖의 항목은 중계에 올리지 않는다.
APP_FIELDS = frozenset(
    {
        "msspsnIdntfccd",  # 실종자 식별 번호(사진 주소, 같은 사람 판단)
        "msspsnIdntfcCd",
        "occrde",  # 발생일
        "age",  # 당시 나이
        "ageNow",  # 현재 나이
        "nm",  # 이름
        "occrAdres",  # 발생 장소
        "sexdstnDscd",  # 성별
        "alldressingDscd",  # 옷차림
        "height",
        "bdwgh",
        "writngTrgetDscd",  # 대상 구분
        "frmDscd",  # 체격
        "faceshpeDscd",  # 얼굴형
        "hairshpeDscd",  # 머리 모양
        "haircolrDscd",  # 머리 색
        "etcSpfeatr",  # 기타 특징
    }
)
# 사진으로 볼 항목 이름. 값이 사진 주소일 때만 남긴다.
PHOTO_KEY_PARTS = ("photo", "img", "image", "file")


class FetchError(Exception):
    """code는 짧은 영문 코드만 담는다. 공개 파일과 공개 로그에는 이 코드만 쓴다."""

    def __init__(self, code: str):
        super().__init__(code)
        self.code = code


Poster = Callable[[str, dict], str]


def post(url: str, params: dict[str, str]) -> str:
    data = urllib.parse.urlencode(params).encode()
    request = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/x-www-form-urlencoded", "User-Agent": "missing-widget-relay"},
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=40) as response:
                return response.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as e:
            if attempt == 2:
                raise FetchError(f"HTTP_{e.code}") from None
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            # 주소에 키가 없지만(POST 본문), 예외 글은 남기지 않고 코드만 쓴다.
            if attempt == 2:
                raise FetchError("CONNECT") from None
        time.sleep(5 * (attempt + 1))
    raise FetchError("CONNECT")


def _total(value) -> int | None:
    if value is None:
        return None
    digits = "".join(ch for ch in str(value) if ch.isdigit())
    return int(digits) if digits else None


def _row_key(item: dict) -> str:
    code = item.get("msspsnIdntfccd") or item.get("msspsnIdntfcCd")
    if code not in (None, ""):
        return str(code)
    raw = json.dumps(item, ensure_ascii=False, sort_keys=True)
    return "row-" + hashlib.sha256(raw.encode()).hexdigest()[:16]


@dataclass
class Page:
    total: int | None
    items: list[dict]


def parse_page(text: str) -> Page:
    """앱의 Safe182Parser.parse와 같은 규칙. 0건은 총건수가 0일 때만 받아들인다."""
    text = text.strip()
    if text.startswith("<"):
        raise FetchError("XML")
    try:
        root = json.loads(text)
    except json.JSONDecodeError:
        raise FetchError("PARSE") from None
    if not isinstance(root, dict):
        raise FetchError("PARSE")
    result = root.get("result")
    if result is not None and str(result) != "00":
        code = "".join(ch for ch in str(result) if ch.isalnum())[:8] or "X"
        raise FetchError(f"RESULT_{code}")
    total = _total(root.get("totalCount"))
    items = root.get("list")
    if items is None:
        if total == 0:
            return Page(0, [])
        raise FetchError("NOLIST")
    if not isinstance(items, list):
        raise FetchError("LIST")
    if any(not isinstance(x, dict) for x in items):
        raise FetchError("LIST")
    return Page(total, items)


@dataclass
class Collector:
    """앱의 Safe182Collector와 같은 규칙으로 쪽들을 모은다."""

    page_size: int = PAGE_SIZE
    max_pages: int = MAX_PAGES
    rows: dict = field(default_factory=dict)
    total: int | None = None
    pages: int = 0
    last_page_rows: int = 0
    stalled: bool = False

    def add(self, page: Page) -> bool:
        """한 쪽을 더한다. 다음 쪽을 받아야 하면 True."""
        self.pages += 1
        if page.total is not None:
            self.total = page.total
        before = len(self.rows)
        for item in page.items:
            self.rows.setdefault(_row_key(item), item)
        self.last_page_rows = len(page.items)
        if len(self.rows) == before:
            self.stalled = len(page.items) > 0
            return False
        if self.pages >= self.max_pages:
            return False
        if self.total is not None:
            return len(self.rows) < self.total
        return len(page.items) >= self.page_size

    def finish(self) -> dict:
        total, got = self.total, len(self.rows)
        if total is not None and total > 0 and got == 0:
            raise FetchError("EMPTY")
        if total is not None and got < total and self.stalled:
            incomplete = f"같은 쪽이 되풀이돼 {total}건 중 {got}건만 받았어요"
        elif total is not None and got < total:
            incomplete = f"{total}건 중 {got}건만 받았어요"
        elif total is None and self.pages >= self.max_pages and self.last_page_rows >= self.page_size:
            incomplete = f"목록을 끝까지 받지 못했어요({got}건까지)"
        else:
            incomplete = None
        page = {"result": "00", "totalCount": total if total is not None else got, "list": list(self.rows.values())}
        if incomplete:
            page["incomplete"] = incomplete
        return page


def fetch_all(url: str, extra: dict[str, str], esntl_id: str, auth_key: str, poster: Poster | None = None) -> dict:
    send = poster or post
    collector = Collector()
    page_no = 1
    while True:
        params = {"esntlId": esntl_id, "authKey": auth_key, "rowSize": str(PAGE_SIZE), "page": str(page_no), **extra}
        if not collector.add(parse_page(send(url, params))):
            break
        page_no += 1
    return collector.finish()


def minimize(items: list[dict]) -> list[dict]:
    """앱이 쓰는 항목과 사진 주소만 남긴다. split_inline_photos 다음에 부른다."""
    out = []
    for item in items:
        kept = {k: v for k, v in item.items() if k in APP_FIELDS and v not in (None, "")}
        for k, v in item.items():
            if k in kept or not any(part in k.lower() for part in PHOTO_KEY_PARTS):
                continue
            if isinstance(v, str) and v.startswith(("https://", "http://")):
                kept[k] = v
        out.append(kept)
    return out


def split_inline_photos(items: list[dict], out: Path, base_url: str) -> int:
    """응답 안에 글로 들어 있는 사진을 v1/photos/<해시>.jpg 파일로 떼어 내고 그 주소로 바꾼다."""
    count = 0
    for item in items:
        for key, value in list(item.items()):
            k = key.lower()
            if not (isinstance(value, str) and len(value) > 1000 and not value.startswith("http")):
                continue
            if not any(t in k for t in ("photo", "img", "image")):
                continue
            try:
                raw = base64.b64decode(value, validate=False)
            except (binascii.Error, ValueError):
                continue
            if len(raw) < 100:
                continue
            name = hashlib.sha256(raw).hexdigest()[:24] + ".jpg"
            target = out / "v1" / "photos" / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(raw)
            item[key] = f"{base_url}v1/photos/{name}"
            count += 1
    return count


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--out", required=True, help="Pages에 올릴 폴더")
    parser.add_argument("--base-url", required=True, help="Pages 주소. 예: https://owner.github.io/repo/")
    args = parser.parse_args()

    esntl_id = os.environ.get("SAFE182_ESNTL_ID", "").strip()
    auth_key = os.environ.get("SAFE182_AUTH_KEY", "").strip()
    if not esntl_id or not auth_key:
        print("::error::SAFE182_ESNTL_ID, SAFE182_AUTH_KEY 비밀값이 없습니다", file=sys.stderr)
        return 1
    base_url = args.base_url if args.base_url.endswith("/") else args.base_url + "/"
    out = Path(args.out)
    (out / "v1").mkdir(parents=True, exist_ok=True)

    today = dt.datetime.now(KST).date()
    try:
        missing = fetch_all(
            MISSING_URL,
            {
                "detailDate1": (today - dt.timedelta(days=MISSING_WINDOW_DAYS)).isoformat(),
                "detailDate2": today.isoformat(),
            },
            esntl_id,
            auth_key,
        )
    except FetchError as e:
        print(f"::error::실종 목록을 받지 못했습니다: {e.code}", file=sys.stderr)
        return 1

    alerts: dict | None
    alert_error: str | None = None
    try:
        alerts = fetch_all(
            ALERT_URL,
            {"occrde": (today - dt.timedelta(days=ALERT_WINDOW_DAYS)).strftime("%Y%m%d")},
            esntl_id,
            auth_key,
        )
    except FetchError as e:
        # 앱과 같이, 실종경보만 실패하면 실종 목록은 올리고 짧은 코드만 적어 둔다(앱은 "일부만 확인").
        alerts = None
        alert_error = f"실종경보 목록을 받지 못했어요({e.code})"
        print(f"::warning::실종경보 목록을 받지 못했습니다: {e.code}", file=sys.stderr)

    photos = split_inline_photos(missing["list"], out, base_url)
    missing["list"] = minimize(missing["list"])
    if alerts is not None:
        photos += split_inline_photos(alerts["list"], out, base_url)
        alerts["list"] = minimize(alerts["list"])

    latest = {
        "version": FORMAT_VERSION,
        "fetchedAt": int(time.time() * 1000),
        "source": "경찰청 안전Dream",
        "missing": missing,
        "alerts": alerts,
        "alertError": alert_error,
    }
    (out / "v1" / "latest.json").write_text(json.dumps(latest, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    # 자료는 검색에 걸리지 않게 하되, 개인정보처리방침(pages/privacy)은 누구나 찾아 열 수 있게 둔다(Play 요건).
    (out / "robots.txt").write_text("User-agent: *\nAllow: /privacy/\nDisallow: /\n", encoding="utf-8")
    (out / "index.html").write_text(
        "<!doctype html><meta charset=utf-8><meta name=robots content=noindex>"
        "<title>실종자 위젯 자료</title><p>실종자 위젯 앱이 읽는 자료 주소입니다. 자료 출처: 경찰청</p>\n",
        encoding="utf-8",
    )
    size = (out / "v1" / "latest.json").stat().st_size
    alert_count = len(alerts["list"]) if alerts is not None else 0
    notes = [x for x in (missing.get("incomplete"), alerts and alerts.get("incomplete")) if x]
    print(f"실종 {len(missing['list'])}건, 실종경보 {alert_count}건, 떼어 낸 사진 {photos}개, latest.json {size // 1024}KB")
    for note in notes:
        print(f"::warning::일부만 받음: {note}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
