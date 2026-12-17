#!/usr/bin/env python3
"""
전국 행정동 목록(이름, 시군구, 시군구 코드, 중심 좌표)을 앱 자산으로 만든다.

자료: 통계청 SGIS 행정동 경계를 정리한 vuski/admdongkor (데이터 CC BY 4.0).
      https://github.com/vuski/admdongkor  — 앱 화면과 README에 출처를 표시한다.

사용:
  python3 tools/dongs/build_dongs.py --version ver20261001 --out feature/settings/src/main/assets/dongs.json
  python3 tools/dongs/build_dongs.py --input 받은파일.geojson --out ...   (이미 받은 파일로)

표준 라이브러리만 쓴다. 중심 좌표는 경계 다각형의 면적 가중 무게중심이다(동네 판단용 대략값).
"""
import argparse
import io
import json
import os
import sys
import urllib.request
import zipfile

REPO = "vuski/admdongkor"
SOURCE = "통계청 SGIS 행정동 경계 · vuski/admdongkor (CC BY 4.0)"

SIDO_SHORT = {
    "서울특별시": "서울", "부산광역시": "부산", "대구광역시": "대구", "인천광역시": "인천",
    "광주광역시": "광주", "대전광역시": "대전", "울산광역시": "울산", "세종특별자치시": "세종",
    "경기도": "경기", "강원도": "강원", "강원특별자치도": "강원", "충청북도": "충북", "충청남도": "충남",
    "전라북도": "전북", "전북특별자치도": "전북", "전라남도": "전남", "경상북도": "경북", "경상남도": "경남",
    "제주특별자치도": "제주",
}


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "missing-widget-build"})
    token = os.environ.get("GITHUB_TOKEN")
    if token and url.startswith("https://api.github.com/"):
        req.add_header("Authorization", "Bearer " + token)
        req.add_header("Accept", "application/vnd.github+json")
    with urllib.request.urlopen(req, timeout=300) as r:
        return r.read()


def download_geojson(version):
    listing = json.loads(fetch(f"https://api.github.com/repos/{REPO}/contents/{version}"))
    files = [f for f in listing if f.get("type") == "file"]
    pick = [f for f in files if f["name"].lower().endswith(".geojson")] or [f for f in files if f["name"].lower().endswith(".zip")]
    if not pick:
        sys.exit(f"{version}에 geojson 파일이 없습니다: {[f['name'] for f in files]}")
    # 이름에 HangJeongDong이 있는 것을 먼저 고른다.
    pick.sort(key=lambda f: (0 if "hangjeongdong" in f["name"].lower() else 1, f["name"]))
    target = pick[0]
    print(f"받는 파일: {version}/{target['name']} ({target.get('size', 0) // 1024} KB)")
    data = fetch(target["download_url"])
    if data.startswith(b"version https://git-lfs"):
        data = fetch(f"https://media.githubusercontent.com/media/{REPO}/master/{target['path']}")
    if target["name"].lower().endswith(".zip"):
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            name = next(n for n in z.namelist() if n.lower().endswith(".geojson"))
            data = z.read(name)
    return data


def ring_stats(ring):
    """(부호 없는 면적, 중심 x, 중심 y). 면적이 0이면 None."""
    pts = [(p[0], p[1]) for p in ring]
    if len(pts) < 3:
        return None
    a = cx = cy = 0.0
    for (x0, y0), (x1, y1) in zip(pts, pts[1:] + pts[:1]):
        cross = x0 * y1 - x1 * y0
        a += cross
        cx += (x0 + x1) * cross
        cy += (y0 + y1) * cross
    if a == 0:
        return None
    return abs(a / 2), cx / (3 * a), cy / (3 * a)


def centroid(geometry):
    if geometry["type"] == "Polygon":
        polygons = [geometry["coordinates"]]
    elif geometry["type"] == "MultiPolygon":
        polygons = geometry["coordinates"]
    else:
        return None
    total = sx = sy = 0.0
    for rings in polygons:
        for i, ring in enumerate(rings):
            s = ring_stats(ring)
            if s is None:
                continue
            sign = 1 if i == 0 else -1  # 첫 고리는 바깥, 나머지는 구멍
            total += sign * s[0]
            sx += sign * s[0] * s[1]
            sy += sign * s[0] * s[2]
    if total <= 0:
        return None
    return sy / total, sx / total  # (lat, lng)


def build(geojson_bytes, version):
    features = json.loads(geojson_bytes)["features"]
    out, skipped = [], 0
    for f in features:
        props = f.get("properties") or {}
        full = (props.get("adm_nm") or "").split()
        code = str(props.get("adm_cd2") or "")
        c = centroid(f.get("geometry") or {})
        if len(full) < 2 or c is None:
            skipped += 1
            continue
        lat, lng = c
        if not (33.0 <= lat <= 39.0 and 124.0 <= lng <= 132.0):
            skipped += 1
            continue
        sigungu = " ".join([SIDO_SHORT.get(full[0], full[0])] + full[1:-1])
        out.append({
            "name": full[-1],
            "sigungu": sigungu,
            "sigunguCode": code[:5] if len(code) >= 5 else "",
            "code": code,
            "lat": round(lat, 4),
            "lng": round(lng, 4),
        })
    out.sort(key=lambda d: (d["sigungu"], d["name"]))
    print(f"행정동 {len(out)}곳, 건너뜀 {skipped}곳")
    return {"source": SOURCE, "version": version, "dongs": out}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--version", default="ver20261001", help="admdongkor 버전 폴더")
    ap.add_argument("--input", help="이미 받은 geojson 파일")
    ap.add_argument("--out", required=True)
    ap.add_argument("--min-count", type=int, default=3000, help="이보다 적으면 실패로 본다")
    args = ap.parse_args()

    data = open(args.input, "rb").read() if args.input else download_geojson(args.version)
    result = build(data, args.version if not args.input else os.path.basename(args.input))
    if len(result["dongs"]) < args.min_count:
        sys.exit(f"행정동이 {len(result['dongs'])}곳뿐입니다. 자료를 확인하세요.")
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as fp:
        json.dump(result, fp, ensure_ascii=False, separators=(",", ":"))
    print(f"저장: {args.out} ({os.path.getsize(args.out) // 1024} KB)")


if __name__ == "__main__":
    main()
