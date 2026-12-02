"""독도(와 0단계의 울릉도)를 지도 GeoJSON 4단계에 넣는다 (D-034, 개발 도구).

원본 경계 데이터에서 만든 지도에는 독도가 없다 (작은 섬이라 단순화·섬 거르기에서 빠짐).
위치와 크기는 이 프로젝트가 쓰는 고도 자료 NOAA ETOPO 2022(15초 타일)에서 높이 20m보다 높은 칸들을 감싸는
타원으로 정한다 (동도·서도를 하나의 둥근 섬으로 그림. 지도 스타일이 둥근 단순화라 화면에서 보이는 크기를 우선함).

- 1~3단계: 경상북도(시·도), 울릉군(시·군·구)에 독도를 더한다
- 0단계: 작은 섬을 걸러 울릉도도 없으므로, 1단계 경상북도의 울릉도 모양과 독도를 대한민국에 더한다
- 이미 들어 있으면 다시 넣지 않는다 (여러 번 실행해도 같음)

사용: python3 -I tools/map/add_dokdo.py  (tools/map/build-map-data.sh가 마지막에 부른다)
"""
import json
import math
import os

MAP_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/data/map")
# ETOPO 2022 15초 격자에서 20m보다 높은 칸(37.2313~37.2479°N, 131.8521~131.8646°E 칸 가운데)을 칸 가장자리까지 감싼 타원
DOKDO_CENTER = (131.8583, 37.2396)   # (경도, 위도)
DOKDO_RADIUS = (0.0083, 0.0104)      # (경도 방향, 위도 방향) 반지름, 도
POINTS = 24
ULLEUNG_MIN_LON = 130.7              # 이보다 동쪽에 있는 고리는 울릉도·독도
DOKDO_MIN_LON = 131.5


def dokdo_ring():
    """독도 타원을 바깥 고리(시계 방향, 처음 점으로 닫음)로 만든다.

    Returns:
        [[경도, 위도], ...]
    """
    ring = []
    for i in range(POINTS + 1):
        angle = -2 * math.pi * (i % POINTS) / POINTS
        ring.append([round(DOKDO_CENTER[0] + DOKDO_RADIUS[0] * math.cos(angle), 4),
                     round(DOKDO_CENTER[1] + DOKDO_RADIUS[1] * math.sin(angle), 4)])
    return ring


def polygons(geometry):
    """Polygon·MultiPolygon 도형의 다각형 목록을 돌려준다.

    Args:
        geometry: GeoJSON geometry

    Returns:
        다각형(고리 목록)의 목록
    """
    return [geometry["coordinates"]] if geometry["type"] == "Polygon" else geometry["coordinates"]


def has_ring_east_of(geometry, lon):
    """도형에 주어진 경도보다 동쪽에 있는 고리가 있는지 알려 준다.

    Args:
        geometry: GeoJSON geometry
        lon: 경도

    Returns:
        있으면 True
    """
    return any(min(p[0] for p in poly[0]) > lon for poly in polygons(geometry))


def add_polygon(feature, polygon):
    """지역에 다각형 하나를 더한다 (Polygon이면 MultiPolygon으로 바꾼다).

    Args:
        feature: GeoJSON Feature
        polygon: 고리 목록
    """
    geometry = feature["geometry"]
    feature["geometry"] = {"type": "MultiPolygon", "coordinates": polygons(geometry) + [polygon]}


def load(name):
    """지도 파일을 읽는다.

    Args:
        name: 파일 이름 (확장자 제외)

    Returns:
        GeoJSON FeatureCollection
    """
    with open(os.path.join(MAP_DIR, name + ".geojson"), encoding="utf-8") as f:
        return json.load(f)


def save(name, data):
    """지도 파일을 원래와 같은 모양(한 줄, 공백 없음, UTF-8)으로 쓴다.

    Args:
        name: 파일 이름 (확장자 제외)
        data: GeoJSON FeatureCollection
    """
    with open(os.path.join(MAP_DIR, name + ".geojson"), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))


def find(data, name):
    """이름이 같은 지역을 찾는다.

    Args:
        data: GeoJSON FeatureCollection
        name: 지역 이름

    Returns:
        GeoJSON Feature
    """
    return next(f for f in data["features"] if f["properties"]["name"] == name)


def main():
    """4단계 지도 파일에 독도(0단계는 울릉도도)를 넣는다."""
    sido = load("sido")
    gyeongbuk = find(sido, "경상북도")
    ulleung = [poly for poly in polygons(gyeongbuk["geometry"]) if min(p[0] for p in poly[0]) > ULLEUNG_MIN_LON]
    for name, region in (("sido", "경상북도"), ("sigungu", "울릉군"), ("gu", "울릉군")):
        data = sido if name == "sido" else load(name)
        feature = find(data, region)
        if not has_ring_east_of(feature["geometry"], DOKDO_MIN_LON):
            add_polygon(feature, [dokdo_ring()])
        save(name, data)
        print(f"{name}: {region}에 독도")

    nation = load("peninsula")
    korea = find(nation, "대한민국")
    if not has_ring_east_of(korea["geometry"], ULLEUNG_MIN_LON):
        for poly in ulleung:
            add_polygon(korea, poly)
        add_polygon(korea, [dokdo_ring()])
    save("peninsula", nation)
    print("peninsula: 대한민국에 울릉도·독도")


if __name__ == "__main__":
    main()
