package com.newsbando.map;

import java.awt.geom.Point2D;
import java.util.function.DoubleBinaryOperator;

/**
 * 3D 지도의 카메라: 지도 좌표(x, y, 높이 z) ↔ 화면 좌표 (D-028, D-030, D-034).
 * <p>
 * 한반도 모형은 하나로 고정되어 있고(D-034), 카메라만 확대·이동·기울기·방향을 바꿔 본다. 높이도 지도 좌표라 확대하면
 * 가로·세로·높이가 함께 커진다 (책상 위 모형을 가까이서 보는 것과 같다).
 * <ol>
 *   <li>가운데에서 떨어진 거리를 화면 픽셀로: (dx, dy) = k × (점 − 가운데), 높이 h = k × (z − 기준 높이).
 *       기준 높이는 화면 가운데 땅의 높이라, 카메라가 땅 위를 중심으로 돌고 기운다</li>
 *   <li>방향(북쪽 0°에서 시계 방향)만큼 지도를 반대로 돌린다: (u, v)</li>
 *   <li>화면 가운데를 바라보는 카메라가 기울기만큼 아래(남쪽 화면 쪽)로 내려가 비스듬히 본다 (원근 투영, 거리 D)</li>
 * </ol>
 * 기울기 0°·방향 0°에서 기준 높이의 점은 2D와 똑같은 자리에 그려진다. 계산은 화면 스레드에서만 쓴다. 객체는 바뀌지 않는다.
 */
final class Camera {

    /** 카메라에서 화면 가운데까지 거리 = 화면 높이 × 이 값 (Google Maps 세로 시야각 약 37°와 비슷) */
    static final double DISTANCE_PER_HEIGHT = 1.5;
    /** 이보다 카메라에 가까운 점(거리 D의 비율)은 그리지 않는다 */
    private static final double NEAR = 0.05;
    /** 화면 점에서 지형을 찾을 때 광선을 나누는 칸 수 */
    private static final int PICK_STEPS = 48;

    private final double k;
    private final double cx;
    private final double cy;
    private final double pivot;
    private final double halfW;
    private final double halfH;
    private final double dist;
    private final double sinP;
    private final double cosP;
    private final double sinB;
    private final double cosB;

    /**
     * 카메라를 만든다.
     *
     * @param k       확대 배율 (지도 좌표 → 화면 px)
     * @param tx      이동 x (기울기 0°일 때 화면 = k × 지도 + tx)
     * @param ty      이동 y
     * @param pitch   기울기 (라디안, 0 = 바로 위)
     * @param bearing 방향 (라디안, 북쪽 0에서 시계 방향)
     * @param width   화면 너비 (px)
     * @param height  화면 높이 (px)
     * @param pivot   카메라가 바라보는 높이 (지도 좌표, 화면 가운데 땅 높이)
     */
    Camera(double k, double tx, double ty, double pitch, double bearing, double width, double height, double pivot) {
        this.k = k;
        this.halfW = width / 2;
        this.halfH = height / 2;
        this.cx = (halfW - tx) / k;
        this.cy = (halfH - ty) / k;
        this.pivot = pivot;
        this.dist = DISTANCE_PER_HEIGHT * height;
        this.sinP = Math.sin(pitch);
        this.cosP = Math.cos(pitch);
        this.sinB = Math.sin(bearing);
        this.cosB = Math.cos(bearing);
    }

    /**
     * 카메라가 바라보는 높이를 돌려준다.
     *
     * @return 높이 (지도 좌표)
     */
    double pivot() {
        return pivot;
    }

    /**
     * 확대 배율을 돌려준다.
     *
     * @return 지도 좌표 1당 화면 px (화면 가운데 기준)
     */
    double scale() {
        return k;
    }

    /**
     * 지도 좌표의 점을 화면에 투영한다.
     *
     * @param x   지도 좌표 x
     * @param y   지도 좌표 y
     * @param z   높이 (지도 좌표, 바다 0)
     * @param out 결과 {화면 x, 화면 y, 카메라에서의 깊이}
     * @return 카메라 앞에 있어 그릴 수 있으면 true
     */
    boolean project(double x, double y, double z, double[] out) {
        double dx = k * (x - cx);
        double dy = k * (y - cy);
        double u = dx * cosB + dy * sinB;
        double v = -dx * sinB + dy * cosB;
        double h = k * (z - pivot);
        double depth = dist - v * sinP - h * cosP;
        out[0] = halfW + dist * u / depth;
        out[1] = halfH + dist * (v * cosP - h * sinP) / depth;
        out[2] = depth;
        return depth > dist * NEAR;
    }

    /**
     * 화면 점을 지나는 광선이 기준 높이와 만나는 지도 좌표를 구한다. 확대·이동을 계산할 때 쓴다.
     *
     * @param sx 화면 x
     * @param sy 화면 y
     * @return 지도 좌표, 광선이 닿지 않으면(지평선 위) 화면 가운데의 지도 좌표
     */
    Point2D ground(double sx, double sy) {
        double t = groundT(sx, sy);
        return t > 0 ? along(sx, sy, t) : new Point2D.Double(cx, cy);
    }

    /**
     * 화면 점에 보이는 지형 위 지점을 구한다 (D-030: 클릭·마우스 올림 판정).
     * 가장 높은 곳에서 바다 높이(0)까지 광선을 나눠 내려가며, 처음으로 지형 아래로 들어간 곳을 반씩 좁혀 찾는다.
     *
     * @param sx      화면 x
     * @param sy      화면 y
     * @param maxZ    가장 높은 곳 (지도 좌표)
     * @param surface 지도 좌표 (x, y) → 겉면 높이 (지도 좌표, 바다는 0)
     * @return 지도 좌표
     */
    Point2D pick(double sx, double sy, double maxZ, DoubleBinaryOperator surface) {
        double slope = rayDescent(sx, sy);   // 광선이 t 1만큼 갈 때 내려가는 높이 (px)
        if (slope <= 1e-6) {
            return new Point2D.Double(cx, cy);
        }
        double tGround = (dist * cosP + k * pivot) / slope;   // 바다 높이(0)에 닿는 곳
        double tTop = Math.max(0, (dist * cosP - k * (maxZ - pivot)) / slope);
        double prev = tTop;
        for (int i = 1; i <= PICK_STEPS; i++) {
            double t = tTop + (tGround - tTop) * i / PICK_STEPS;
            if (aboveSurface(sx, sy, t, surface) <= 0) {
                double lo = prev;
                double hi = t;
                for (int j = 0; j < 12; j++) {
                    double mid = (lo + hi) / 2;
                    if (aboveSurface(sx, sy, mid, surface) <= 0) {
                        hi = mid;
                    } else {
                        lo = mid;
                    }
                }
                return along(sx, sy, hi);
            }
            prev = t;
        }
        return along(sx, sy, tGround);
    }

    /**
     * 광선 위 t 지점이 그 아래 겉면보다 얼마나 높은지 구한다.
     *
     * @param sx      화면 x
     * @param sy      화면 y
     * @param t       광선 위치
     * @param surface 지도 좌표 → 겉면 높이
     * @return 높이 차 (px), 0 이하이면 지형 속
     */
    private double aboveSurface(double sx, double sy, double t, DoubleBinaryOperator surface) {
        Point2D p = along(sx, sy, t);
        double rayHeight = dist * cosP - t * rayDescent(sx, sy);
        return rayHeight - k * (surface.applyAsDouble(p.getX(), p.getY()) - pivot);
    }

    /**
     * 광선이 t 1만큼 갈 때 내려가는 높이를 구한다. 광선 방향 = (a, b·cos − sin, −b·sin − cos), a·b는 화면 점의 정규 좌표.
     *
     * @param sx 화면 x
     * @param sy 화면 y
     * @return 내려가는 높이 (px), 0 이하이면 땅에 닿지 않음
     */
    private double rayDescent(double sx, double sy) {
        double b = (sy - halfH) / dist;
        return b * sinP + cosP;
    }

    /**
     * 광선이 기준 높이에 닿는 위치 t를 구한다.
     *
     * @param sx 화면 x
     * @param sy 화면 y
     * @return t, 닿지 않으면 0 이하
     */
    private double groundT(double sx, double sy) {
        double descent = rayDescent(sx, sy);
        return descent > 1e-6 ? dist * cosP / descent : -1;
    }

    /**
     * 카메라에서 화면 점 쪽으로 t만큼 간 곳의 지도 좌표(높이 제외)를 구한다.
     *
     * @param sx 화면 x
     * @param sy 화면 y
     * @param t  광선 위치
     * @return 지도 좌표
     */
    private Point2D along(double sx, double sy, double t) {
        double a = (sx - halfW) / dist;
        double b = (sy - halfH) / dist;
        double u = t * a;
        double v = dist * sinP + t * (b * cosP - sinP);
        double dx = u * cosB - v * sinB;
        double dy = u * sinB + v * cosB;
        return new Point2D.Double(cx + dx / k, cy + dy / k);
    }
}
