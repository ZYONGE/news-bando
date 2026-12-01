package com.newsbando.map;

import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 단계 레이어의 해안선(육지 판의 옆면을 세울 바깥 경계) (D-032).
 * <p>
 * 이웃 지역은 경계선을 똑같은 좌표로 함께 쓰므로, 레이어의 모든 경계 선분 중 <b>한 번만 나오는 선분</b>이 바다와 닿은 선분이다.
 * 선분마다 바깥(바다) 쪽 방향을 구하고, 꼭짓점에서는 이웃 선분의 방향을 평균해 둥근 모서리를 안쪽으로 깎을 때 틈이 없게 한다.
 * 시작 불러오기 스레드에서 한 번 만든다.
 */
final class Coastline {

    /** 선분 끝점들 (지도 좌표): 선분 i = (x0[i], y0[i]) → (x1[i], y1[i]) */
    final double[] x0;
    final double[] y0;
    final double[] x1;
    final double[] y1;
    /** 끝점의 바깥쪽 방향 (단위 벡터, 지도 좌표) */
    final double[] nx0;
    final double[] ny0;
    final double[] nx1;
    final double[] ny1;
    /** 해안선 전체를 하나의 경로로 (지역 그림에서 옆면 자리를 지울 때 쓴다) */
    final Path2D path;

    /**
     * 선분 하나를 순서 없이 가리키는 열쇠 (두 끝점 좌표의 비트 값).
     *
     * @param ax 끝점 a x
     * @param ay 끝점 a y
     * @param bx 끝점 b x
     * @param by 끝점 b y
     */
    private record SegmentKey(long ax, long ay, long bx, long by) {

        /**
         * 두 끝점으로 열쇠를 만든다. 끝점 순서를 맞춰 방향이 반대인 같은 선분도 같은 열쇠가 된다.
         *
         * @param a 끝점
         * @param b 끝점
         * @return 열쇠
         */
        static SegmentKey of(double[] a, double[] b) {
            long[] p = {Double.doubleToLongBits(a[0]), Double.doubleToLongBits(a[1])};
            long[] q = {Double.doubleToLongBits(b[0]), Double.doubleToLongBits(b[1])};
            boolean swap = p[0] > q[0] || (p[0] == q[0] && p[1] > q[1]);
            return swap ? new SegmentKey(q[0], q[1], p[0], p[1]) : new SegmentKey(p[0], p[1], q[0], q[1]);
        }
    }

    /**
     * 한 번만 나온 선분 하나 (어느 지역의 경계인지와 함께).
     *
     * @param a      시작점
     * @param b      끝점
     * @param region 이 선분을 가진 지역
     */
    private record Edge(double[] a, double[] b, MapRegion region) {
    }

    /**
     * 레이어의 지역들에서 해안선을 찾는다.
     *
     * @param regions 한 단계 레이어의 모든 지역 (흐린 배경 포함)
     */
    Coastline(List<MapRegion> regions) {
        Map<SegmentKey, Edge> once = new HashMap<>();
        Map<SegmentKey, Boolean> seen = new HashMap<>();
        double[] c = new double[6];
        for (MapRegion r : regions) {
            double[] start = null;
            double[] prev = null;
            for (PathIterator it = r.shape().getPathIterator(null); !it.isDone(); it.next()) {
                int type = it.currentSegment(c);
                double[] p = type == PathIterator.SEG_CLOSE ? start : new double[] {c[0], c[1]};
                if (type == PathIterator.SEG_MOVETO) {
                    start = p;
                } else if (prev != null && p != null && (prev[0] != p[0] || prev[1] != p[1])) {
                    SegmentKey key = SegmentKey.of(prev, p);
                    if (seen.put(key, Boolean.TRUE) == null) {
                        once.put(key, new Edge(prev, p, r));
                    } else {
                        once.remove(key);   // 두 번 나왔으면 이웃 지역 사이의 경계
                    }
                }
                prev = type == PathIterator.SEG_CLOSE ? null : p;
            }
        }

        List<Edge> edges = new ArrayList<>(once.values());
        int n = edges.size();
        x0 = new double[n];
        y0 = new double[n];
        x1 = new double[n];
        y1 = new double[n];
        nx0 = new double[n];
        ny0 = new double[n];
        nx1 = new double[n];
        ny1 = new double[n];
        path = new Path2D.Double();
        Map<Point2D, double[]> vertexNormals = new HashMap<>();
        double[][] normals = new double[n][];
        for (int i = 0; i < n; i++) {
            Edge e = edges.get(i);
            normals[i] = outward(e);
            for (double[] p : new double[][] {e.a(), e.b()}) {
                double[] sum = vertexNormals.computeIfAbsent(new Point2D.Double(p[0], p[1]), k -> new double[2]);
                sum[0] += normals[i][0];
                sum[1] += normals[i][1];
            }
            path.moveTo(e.a()[0], e.a()[1]);
            path.lineTo(e.b()[0], e.b()[1]);
        }
        for (int i = 0; i < n; i++) {
            Edge e = edges.get(i);
            x0[i] = e.a()[0];
            y0[i] = e.a()[1];
            x1[i] = e.b()[0];
            y1[i] = e.b()[1];
            double[] na = unit(vertexNormals.get(new Point2D.Double(x0[i], y0[i])), normals[i]);
            double[] nb = unit(vertexNormals.get(new Point2D.Double(x1[i], y1[i])), normals[i]);
            nx0[i] = na[0];
            ny0[i] = na[1];
            nx1[i] = nb[0];
            ny1[i] = nb[1];
        }
    }

    /**
     * 선분 수를 돌려준다.
     *
     * @return 해안선 선분 수
     */
    int size() {
        return x0.length;
    }

    /**
     * 선분의 바깥(바다) 쪽 단위 방향을 구한다. 선분 가운데에서 한쪽으로 조금 옮긴 점이 지역 안이면 반대쪽이 바깥이다.
     *
     * @param e 선분
     * @return {x, y}
     */
    private static double[] outward(Edge e) {
        double dx = e.b()[0] - e.a()[0];
        double dy = e.b()[1] - e.a()[1];
        double len = Math.hypot(dx, dy);
        double nx = dy / len;
        double ny = -dx / len;
        double eps = Math.min(len * 0.25, 1e-6);
        double mx = (e.a()[0] + e.b()[0]) / 2 + nx * eps;
        double my = (e.a()[1] + e.b()[1]) / 2 + ny * eps;
        return e.region().shape().contains(mx, my) ? new double[] {-nx, -ny} : new double[] {nx, ny};
    }

    /**
     * 꼭짓점 방향 합을 단위 벡터로 만든다. 합이 0에 가까우면(뾰족한 곳) 선분 방향을 쓴다.
     *
     * @param sum      이웃 선분 방향의 합
     * @param fallback 선분 자신의 방향
     * @return 단위 벡터
     */
    private static double[] unit(double[] sum, double[] fallback) {
        double len = Math.hypot(sum[0], sum[1]);
        return len < 0.3 ? fallback : new double[] {sum[0] / len, sum[1] / len};
    }
}
