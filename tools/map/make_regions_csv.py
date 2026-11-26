"""지도 GeoJSON 3개(sido, sigungu, gu)에서 지역 목록 CSV(regions.csv)를 만든다.

실행: python3 -I tools/map/make_regions_csv.py   (저장소 루트에서, build-map-data.sh 다음에)
"""
import csv
import json
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "src/main/resources/data/map"
OUT = ROOT / "src/main/resources/data/regions.csv"

# 헤드라인에서 자주 쓰는 시·도 약칭 (시·도 코드 → 약칭)
SIDO_SHORT = {
    "11": "서울", "26": "부산", "27": "대구", "28": "인천", "12": "전남광주",
    "30": "대전", "31": "울산", "36": "세종", "41": "경기", "51": "강원",
    "43": "충북", "44": "충남", "47": "경북", "48": "경남", "50": "제주",
    "52": "전북", "99": "북한",
}


def load_properties(name):
    """data 폴더의 GeoJSON 파일 하나를 읽어 feature들의 properties 목록을 돌려준다.

    :param name: 파일 이름 (예: "sido.geojson")
    :return: properties 딕셔너리 목록
    """
    with open(DATA / name, encoding="utf-8") as f:
        return [feature["properties"] for feature in json.load(f)["features"]]


def short_name(region):
    """상위 지역의 약칭을 돌려준다. 시·군·구는 시·도 약칭, 일반구는 '시'를 뗀 특례시 이름이다.

    :param region: properties 딕셔너리
    :return: 약칭 문자열, 시·도이면 빈 문자열
    """
    if region["level"] == "sido":
        return ""
    if region["level"] == "gu":
        return region["parentName"].removesuffix("시")
    return SIDO_SHORT[region["parentCode"]]


def duplicate_names(regions):
    """같은 단계 안에서 이름이 같은데 상위 지역이 다른 지역 이름들을 찾는다.

    :param regions: properties 딕셔너리 목록
    :return: (level, name) 쌍의 집합
    """
    parents = defaultdict(set)
    for r in regions:
        parents[(r["level"], r["name"])].add(r["parentCode"])
    return {key for key, codes in parents.items() if len(codes) > 1}


def main():
    """세 GeoJSON을 읽어 regions.csv를 쓴다."""
    # sigungu.geojson에는 배경용 세종·북한(level="sido")이, gu.geojson에는 배경용 전국 시·군·구도 들어 있으므로
    # 각 파일에서 그 단계의 지역만 고른다.
    sigungu = [r for r in load_properties("sigungu.geojson") if r["level"] == "sigungu"]
    gu = [r for r in load_properties("gu.geojson") if r["level"] == "gu"]
    regions = load_properties("sido.geojson") + sigungu + gu
    duplicates = duplicate_names(regions)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["code", "name", "level", "parent_code", "parent_name", "short_parent", "is_duplicate_name"])
        for r in regions:
            writer.writerow([
                r["code"], r["name"], r["level"], r["parentCode"] or "", r["parentName"] or "",
                short_name(r), str((r["level"], r["name"]) in duplicates).lower(),
            ])
    print(f"{OUT}: {len(regions)} rows, duplicate names: {sorted({n for _, n in duplicates})}")


if __name__ == "__main__":
    main()
