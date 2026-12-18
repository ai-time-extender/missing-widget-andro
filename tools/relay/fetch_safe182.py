#!/usr/bin/env python3
"""경찰청 안전Dream 실종 자료를 받아 앱이 읽는 파일 하나(v1/latest.json)로 만든다.

GitHub Actions(.github/workflows/relay.yml)가 30분마다 돌리고, 결과를 GitHub Pages에 올린다.
배포판 앱은 안전Dream 대신 이 파일을 받으므로 앱 안에 인증키가 들어가지 않는다.

- 인증키는 환경 변수(SAFE182_ESNTL_ID, SAFE182_AUTH_KEY)에서만 읽고, 로그나 파일에 쓰지 않는다.
- 받는 범위는 앱의 직접 받기와 같다: 최근 1년 실종 + 최근 7일 실종경보, 각 최대 500건.
- 경찰청 응답 모양(result, msg, totalCount, list)을 그대로 둔다. 앱은 같은 해석기로 읽는다.
  사진이 응답 안에 글(base64)로 들어 있으면 파일로 떼어 내고 그 주소를 넣는다(받는 양을 줄이려고).
- 받기에 실패하면 0이 아닌 값으로 끝나 새로 올리지 않는다. 앞서 올린 자료가 그대로 남는다.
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
from pathlib import Path

MISSING_URL = "https://www.safe182.go.kr/api/lcm/findChildList.do"
ALERT_URL = "https://www.safe182.go.kr/api/lcm/amberList.do"
PAGE_SIZE = 100
MAX_PAGES = 5
MISSING_WINDOW_DAYS = 365
ALERT_WINDOW_DAYS = 7
KST = dt.timezone(dt.timedelta(hours=9))
FORMAT_VERSION = 1


class FetchError(Exception):
    pass


def post(url: str, params: dict[str, str]) -> str:
    data = urllib.parse.urlencode(params).encode()
    request = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/x-www-form-urlencoded", "User-Agent": "missing-widget-relay"},
    )
    last: Exception | None = None
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=40) as response:
                return response.read().decode("utf-8", errors="replace")
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            # 주소에 키가 없고(POST 본문), 예외 글에도 본문은 담기지 않는다.
            last = e
            time.sleep(5 * (attempt + 1))
    raise FetchError(f"연결 실패: {type(last).__name__}: {last}")


def fetch_all(url: str, extra: dict[str, str], esntl_id: str, auth_key: str) -> dict:
    items: list[dict] = []
    total = None
    msg = "OK"
    for page in range(1, MAX_PAGES + 1):
        params = {"esntlId": esntl_id, "authKey": auth_key, "rowSize": str(PAGE_SIZE), "page": str(page), **extra}
        text = post(url, params).strip()
        if text.startswith("<"):
            raise FetchError("JSON이 아닌 응답(XML/HTML)을 받았어요")
        try:
            root = json.loads(text)
        except json.JSONDecodeError as e:
            raise FetchError(f"응답을 해석하지 못했어요: {e.msg}") from None
        result = str(root.get("result", "00"))
        if result != "00":
            raise FetchError(f"안전Dream 응답 {result}: {root.get('msg') or '오류'}")
        page_items = [x for x in (root.get("list") or []) if isinstance(x, dict)]
        items.extend(page_items)
        if page == 1:
            msg = root.get("msg") or msg
        total = root.get("totalCount", total)
        try:
            total_int = int(total) if total is not None else None
        except (TypeError, ValueError):
            total_int = None
        if len(page_items) < PAGE_SIZE or (total_int is not None and len(items) >= total_int):
            break
    return {"result": "00", "msg": msg, "totalCount": total, "list": items}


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
        print(f"::error::실종 목록을 받지 못했습니다: {e}", file=sys.stderr)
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
        # 앱과 같이, 실종경보만 실패하면 실종 목록은 올리고 오류를 적어 둔다.
        alerts = None
        alert_error = str(e)
        print(f"::warning::실종경보 목록을 받지 못했습니다: {e}", file=sys.stderr)

    photos = split_inline_photos(missing["list"], out, base_url)
    if alerts is not None:
        photos += split_inline_photos(alerts["list"], out, base_url)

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
    print(f"실종 {len(missing['list'])}건, 실종경보 {alert_count}건, 떼어 낸 사진 {photos}개, latest.json {size // 1024}KB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
