"""TopoJSON의 경계선(arc)을 둥글게 다듬어 GeoJSON으로 내보낸다.

이웃한 두 지역은 같은 arc를 함께 쓰므로, arc 단위로 다듬으면 양쪽 경계가 똑같이 바뀌어 틈이 생기지 않는다.
arc 양 끝(세 지역 이상이 만나는 점)은 움직이지 않는다.

실행: python3 -I smooth_topojson.py <입력.topojson> <출력.geojson> <다듬기 횟수>
"""
import json
import sys


def chaikin(points, closed, iterations):
    """Chaikin 방식으로 꺾인 선을 둥글게 만든다. 한 번 할 때마다 꼭짓점이 두 배가 된다.

    :param points: [x, y] 좌표 목록
    :param closed: 닫힌 선(섬 둘레처럼 처음과 끝이 같은 선)이면 True. 열린 선은 양 끝점을 그대로 둔다
    :param iterations: 다듬기 횟수
    :return: 다듬은 좌표 목록
    """
    for _ in range(iterations):
        pts = points[:-1] if closed else points
        n = len(pts)
        out = [] if closed else [pts[0]]
        for i in range(n if closed else n - 1):
            (x0, y0), (x1, y1) = pts[i], pts[(i + 1) % n]
            out.append([0.75 * x0 + 0.25 * x1, 0.75 * y0 + 0.25 * y1])
            out.append([0.25 * x0 + 0.75 * x1, 0.25 * y0 + 0.75 * y1])
        out.append(out[0] if closed else pts[-1])
        points = out
    return points


def build_ring(arc_ids, arcs):
    """arc 번호 목록을 이어 붙여 고리(ring) 하나를 만든다. 음수 번호(~i)는 i번 arc를 거꾸로 쓴다는 뜻이다.

    :param arc_ids: arc 번호 목록
    :param arcs: 다듬은 arc 목록
    :return: 고리 좌표 목록 (처음과 끝이 같음)
    """
    ring = []
    for i in arc_ids:
        arc = arcs[i] if i >= 0 else arcs[~i][::-1]
        ring.extend(arc if not ring else arc[1:])
    return ring


def oriented(ring, clockwise):
    """고리의 방향을 맞춘다. d3-geo는 바깥 고리를 시계 방향, 구멍을 반시계 방향으로 기대한다.

    :param ring: 고리 좌표 목록
    :param clockwise: 시계 방향이어야 하면 True
    :return: 방향을 맞춘 고리
    """
    area = sum(x0 * y1 - x1 * y0 for (x0, y0), (x1, y1) in zip(ring, ring[1:]))
    return ring[::-1] if (area < 0) != clockwise else ring


def rounded(ring):
    """좌표를 소수 4자리(약 11m)로 줄이고, 줄인 뒤 겹치는 연속 점을 지운다.

    :param ring: 고리 좌표 목록
    :return: 줄인 고리 좌표 목록
    """
    out = []
    for x, y in ring:
        point = [round(x, 4), round(y, 4)]
        if not out or out[-1] != point:
            out.append(point)
    return out


def polygon(rings_arc_ids, arcs):
    """TopoJSON 폴리곤 하나(고리들의 arc 번호)를 GeoJSON 폴리곤 좌표로 바꾼다.

    :param rings_arc_ids: 고리마다의 arc 번호 목록. 첫 고리가 바깥, 나머지는 구멍
    :param arcs: 다듬은 arc 목록
    :return: GeoJSON Polygon 좌표
    """
    return [rounded(oriented(build_ring(ids, arcs), i == 0)) for i, ids in enumerate(rings_arc_ids)]


def main():
    """TopoJSON을 읽어 arc를 다듬고 GeoJSON FeatureCollection으로 쓴다."""
    source, target, iterations = sys.argv[1], sys.argv[2], int(sys.argv[3])
    with open(source, encoding="utf-8") as f:
        topology = json.load(f)
    arcs = [chaikin(arc, len(arc) > 3 and arc[0] == arc[-1], iterations) for arc in topology["arcs"]]

    features = []
    for geometry in next(iter(topology["objects"].values()))["geometries"]:
        if geometry["type"] == "Polygon":
            coordinates = polygon(geometry["arcs"], arcs)
        else:
            coordinates = [polygon(p, arcs) for p in geometry["arcs"]]
        features.append({
            "type": "Feature",
            "properties": geometry.get("properties", {}),
            "geometry": {"type": geometry["type"], "coordinates": coordinates},
        })

    with open(target, "w", encoding="utf-8") as f:
        json.dump({"type": "FeatureCollection", "features": features}, f, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    main()
