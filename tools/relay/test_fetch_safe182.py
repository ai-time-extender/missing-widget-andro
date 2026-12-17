"""중계 스크립트 시험. 외부 검토(0.2.0)의 R01~R10 상황을 흉내 낸다.

실행: python3 -m unittest discover -s tools/relay
네트워크는 쓰지 않는다(가짜 응답만).
"""
from __future__ import annotations

import contextlib
import io
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fetch_safe182 as relay  # noqa: E402


def person(i: int, **extra) -> dict:
    row = {
        "msspsnIdntfccd": str(100000 + i),
        "occrde": "20261201",
        "age": 9,
        "nm": f"사람{i}",
        "occrAdres": "서울특별시 마포구 망원동",
        "sexdstnDscd": "남자",
    }
    row.update(extra)
    return row


def page(total, rows, **extra) -> str:
    body = {"result": "00", "msg": "정상", "list": rows}
    if total is not None:
        body["totalCount"] = total
    body.update(extra)
    return json.dumps(body, ensure_ascii=False)


class FakeServer:
    """쪽 번호마다 정해 둔 응답을 돌려준다. 몇 번 불렸는지 센다."""

    def __init__(self, pages: dict[int, str]):
        self.pages = pages
        self.calls: list[int] = []

    def __call__(self, url: str, params: dict) -> str:
        n = int(params["page"])
        self.calls.append(n)
        return self.pages.get(n, page(None, []))


def fetch(pages: dict[int, str]) -> tuple[dict, FakeServer]:
    server = FakeServer(pages)
    return relay.fetch_all("https://example.invalid", {}, "id", "key", poster=server), server


class ParsePageTest(unittest.TestCase):
    def test_r01_empty_object_is_error(self):
        with self.assertRaises(relay.FetchError) as e:
            relay.parse_page("{}")
        self.assertEqual(e.exception.code, "NOLIST")

    def test_r02_total_without_list_is_error(self):
        with self.assertRaises(relay.FetchError) as e:
            relay.parse_page(json.dumps({"result": "00", "totalCount": 25}))
        self.assertEqual(e.exception.code, "NOLIST")

    def test_r03_list_of_numbers_is_error(self):
        with self.assertRaises(relay.FetchError) as e:
            relay.parse_page(json.dumps({"result": "00", "totalCount": 3, "list": [1, 2, 3]}))
        self.assertEqual(e.exception.code, "LIST")

    def test_zero_total_without_list_is_real_zero(self):
        self.assertEqual(relay.parse_page(json.dumps({"result": "00", "totalCount": 0})).items, [])

    def test_xml_and_result_codes_keep_no_provider_text(self):
        with self.assertRaises(relay.FetchError) as e:
            relay.parse_page("<html>오류</html>")
        self.assertEqual(e.exception.code, "XML")
        with self.assertRaises(relay.FetchError) as e:
            relay.parse_page(json.dumps({"result": "99", "msg": "인증키 abc 오류"}))
        self.assertEqual(e.exception.code, "RESULT_99")
        self.assertNotIn("abc", str(e.exception))


class CollectTest(unittest.TestCase):
    def test_r04_short_first_page_keeps_reading_until_total(self):
        rows = [person(i) for i in range(250)]
        result, server = fetch({n: page(250, rows[(n - 1) * 50 : n * 50]) for n in range(1, 6)})
        self.assertEqual(len(result["list"]), 250)
        self.assertNotIn("incomplete", result)
        self.assertEqual(server.calls, [1, 2, 3, 4, 5])

    def test_r05_more_than_500_is_read_to_the_end(self):
        rows = [person(i) for i in range(501)]
        result, _ = fetch({n: page(501, rows[(n - 1) * 100 : n * 100]) for n in range(1, 7)})
        self.assertEqual(len(result["list"]), 501)
        self.assertNotIn("incomplete", result)

    def test_over_page_limit_is_marked_incomplete(self):
        rows = [person(i) for i in range(1200)]
        result, server = fetch({n: page(1200, rows[(n - 1) * 100 : n * 100]) for n in range(1, 13)})
        self.assertEqual(len(server.calls), relay.MAX_PAGES)
        self.assertEqual(len(result["list"]), 1000)
        self.assertEqual(result["incomplete"], "1200건 중 1000건만 받았어요")

    def test_r06_repeated_page_stops_and_dedupes(self):
        rows = [person(i) for i in range(100)]
        result, server = fetch({1: page(200, rows), 2: page(200, rows)})
        self.assertEqual(server.calls, [1, 2])
        self.assertEqual(len(result["list"]), 100)
        self.assertIn("같은 쪽이 되풀이돼", result["incomplete"])

    def test_total_but_no_rows_is_error(self):
        with self.assertRaises(relay.FetchError) as e:
            fetch({1: page(30, [])})
        self.assertEqual(e.exception.code, "EMPTY")

    def test_no_total_short_page_is_complete(self):
        result, server = fetch({1: page(None, [person(i) for i in range(7)])})
        self.assertEqual(server.calls, [1])
        self.assertEqual(result["totalCount"], 7)
        self.assertNotIn("incomplete", result)

    def test_rows_without_code_are_kept_apart(self):
        a = {"occrde": "20261201", "age": 9, "nm": "가", "occrAdres": "서울 마포구 망원동"}
        b = dict(a, nm="나")
        result, _ = fetch({1: page(2, [a, b])})
        self.assertEqual(len(result["list"]), 2)


class MinimizeTest(unittest.TestCase):
    def test_keeps_only_app_fields_and_photo_urls(self):
        row = person(
            1,
            tknphotolength="12",
            tknphotoFile="https://www.safe182.go.kr/photo/1.jpg",
            imgPath="/local/only.jpg",
            protectorPhone="010-0000-0000",
            rnum=1,
            etcSpfeatr="",
        )
        kept = relay.minimize([row])[0]
        self.assertEqual(kept["tknphotoFile"], "https://www.safe182.go.kr/photo/1.jpg")
        for gone in ("tknphotolength", "imgPath", "protectorPhone", "rnum", "etcSpfeatr"):
            self.assertNotIn(gone, kept)
        self.assertEqual(kept["nm"], "사람1")
        self.assertTrue(set(kept) <= relay.APP_FIELDS | {"tknphotoFile"})


class MainTest(unittest.TestCase):
    def run_main(self, poster) -> tuple[int, dict | None, str]:
        with tempfile.TemporaryDirectory() as tmp:
            err = io.StringIO()
            env = {"SAFE182_ESNTL_ID": "id", "SAFE182_AUTH_KEY": "secret-key"}
            argv = ["fetch_safe182.py", "--out", tmp, "--base-url", "https://owner.github.io/repo"]
            with mock.patch.dict(os.environ, env), mock.patch.object(sys, "argv", argv), \
                    mock.patch.object(relay, "post", poster), contextlib.redirect_stderr(err), \
                    contextlib.redirect_stdout(io.StringIO()):
                code = relay.main()
            latest = Path(tmp, "v1", "latest.json")
            data = json.loads(latest.read_text(encoding="utf-8")) if latest.exists() else None
            return code, data, err.getvalue()

    def test_r07_alert_failure_uploads_missing_with_short_code(self):
        def poster(url, params):
            if url == relay.ALERT_URL:
                return json.dumps({"result": "99", "msg": "내부 서버 오류 상세"})
            return page(2, [person(1, extra="x"), person(2)])

        code, data, err = self.run_main(poster)
        self.assertEqual(code, 0)
        self.assertIsNone(data["alerts"])
        self.assertEqual(data["alertError"], "실종경보 목록을 받지 못했어요(RESULT_99)")
        self.assertEqual(len(data["missing"]["list"]), 2)
        self.assertNotIn("extra", data["missing"]["list"][0])
        self.assertNotIn("msg", data["missing"])
        self.assertNotIn("내부 서버 오류 상세", json.dumps(data, ensure_ascii=False) + err)

    def test_missing_failure_does_not_upload(self):
        code, data, err = self.run_main(lambda url, params: "{}")
        self.assertEqual(code, 1)
        self.assertIsNone(data)
        self.assertIn("NOLIST", err)

    def test_key_never_written(self):
        code, data, err = self.run_main(lambda url, params: page(1, [person(1)]))
        self.assertEqual(code, 0)
        self.assertNotIn("secret-key", json.dumps(data) + err)


if __name__ == "__main__":
    unittest.main()
