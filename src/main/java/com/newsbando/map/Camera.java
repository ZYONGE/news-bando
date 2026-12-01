package com.newsbando.map;

import java.awt.geom.Point2D;
import java.util.function.DoubleBinaryOperator;

/**
 * 3D 지도의 카메라: 지도 좌표(x, y, 높이 z) ↔ 화면 좌표 (D-028, D-030).
 * <p>
 * 2D 때의 확대·이동 값(화면 = k × 지도 + (tx, ty))에 기울기와 방향을 더했다. 기울기 0°·방향 0°에서 높이 0인 점은
 * 2D와 똑같은 자리에 그려진다. 회전과 기울이기는 화면 가운데(가운데 지도 좌표)를 중심으로 한다.
 * <ol>
 *   <li>가운데에서 떨어진 거리를 화면 픽셀로: (dx, dy) = k × (점 − 가운데). 높이는 처음부터 화면 px다
 *       (D-032: 확대·축소와 상관없이 같은 높이로 솟음, 카메라보다 높아지지 않아 끝까지 확대해도 깨지지 않음)</li>
 *   <li>방향(북쪽 0°에서 시계 방향)만큼 지도를 반대로 돌린다: (u, v)</li>
 *   <li>화면 가운데를 바라보는 카메라가 기울기만큼 아래(남쪽 화면 쪽)로 내려가 비스듬히 본다 (원근 투영, 거리 D)</li>
 * </ol>
 * 계산은 화면 스레드에서만 쓴다. 객체는 바뀌지 않는다.
 */
final class Camera {

    /** 카메라에서 화면 가운데까지 거리 = 화면 높이 × 이 값 (Google Maps 세로 시야각 약 37°와 비슷) */
    private static final double DISTANCE_PER_HEIGHT = 1.5;
    /** 이보다 카메라에 가까운 점(거리 D의 비율)은 그리지 않는다 */
    private static final double NEAR = 0.05;
    /** 화면 점에서 지형을 찾을 때 광선을 나누는 칸 수 */
    private static final int PICK_STEPS = 48;

    private final double k;
    private final double cx;
    private final double cy;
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
     */
    Camera(double k, double tx, double ty, double pitch, double bearing, double width, double height) {
        this.k = k;
        this.halfW = width / 2;
        this.halfH = height / 2;
        this.cx = (halfW - tx) / k;
        this.cy = (halfH - ty) / k;
        this.dist = DISTANCE_PER_HEIGHT * height;
        this.sinP = Math.sin(pitch);
        this.cosP = Math.cos(pitch);
        this.sinB = Math.sin(bearing);
        this.cosB = Math.cos(bearing);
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
     * @param h   높이 (화면 px)
     * @param out 결과 {화면 x, 화면 y, 카메라에서의 깊이}
     * @return 카메라 앞에 있어 그릴 수 있으면 true
     */
    boolean project(double x, double y, double h, double[] out) {
        double dx = k * (x - cx);
        double dy = k * (y - cy);
        double u = dx * cosB + dy * sinB;
        double v = -dx * sinB + dy * cosB;
        double depth = dist - v * sinP - h * cosP;
        out[0] = halfW + dist * u / depth;
        out[1] = halfH + dist * (v * cosP - h * sinP) / depth;
        out[2] = depth;
        return depth > dist * NEAR;
    }

    /**
     * 화면 점을 지나는 광선이 높이 0인 땅과 만나는 지도 좌표를 구한다. 확대·이동을 계산할 때 쓴다.
     *
     * @param sx 화면 x
     * @param sy 화면 y
     * @return 지도 좌표, 광선이 땅에 닿지 않으면(지평선 위) 화면 가운데의 지도 좌표
     */
    Point2D ground(double sx, double sy) {
        double t = groundT(sx, sy);
        return t > 0 ? along(sx, sy, t) : new Point2D.Double(cx, cy);
    }

    /**
     * 화면 점에 보이는 지형 위 지점을 구한다 (D-030: 클릭·마우스 올림 판정).
     * 가장 높은 산 높이에서 땅까지 광선을 나눠 내려가며, 처음으로 지형 아래로 들어간 곳을 반씩 좁혀 찾는다.
     *
     * @param sx        화면 x
     * @param sy        화면 y
     * @param maxHeight 가장 높은 곳 (화면 px)
     * @param surface   지도 좌표 (x, y) → 겉면 높이 (화면 px, 바다는 0)
     * @return 지도 좌표
     */
    Point2D pick(double sx, double sy, double maxHeight, DoubleBinaryOperator surface) {
        double tGround = groundT(sx, sy);
        if (tGround <= 0) {
            return new Point2D.Double(cx, cy);
        }
        double slope = rayDescent(sx, sy);   // 광선이 t 1만큼 갈 때 내려가는 높이 (px)
        double tTop = Math.max(0, (dist * cosP - maxHeight) / slope);
        double prev = tTop;
        for (int i = 1; i <= PICK_STEPS; i++) {
            double t = tTop + (tGround - tTop) * i / PICK_STEPS;
            if (aboveGround(sx, sy, t, surface) <= 0) {
                double lo = prev;
                double hi = t;
                for (int j = 0; j < 12; j++) {
                    double mid = (lo + hi) / 2;
                    if (aboveGround(sx, sy, mid, surface) <= 0) {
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
     * 광선 위 t 지점이 그 아래 지형보다 얼마나 높은지 구한다.
     *
     * @param sx      화면 x
     * @param sy      화면 y
     * @param t       광선 위치
     * @param surface 지도 좌표 → 겉면 높이
     * @return 높이 차 (px), 0 이하이면 지형 속
     */
    private double aboveGround(double sx, double sy, double t, DoubleBinaryOperator surface) {
        Point2D p = along(sx, sy, t);
        double rayHeight = dist * cosP - t * rayDescent(sx, sy);
        return rayHeight - surface.applyAsDouble(p.getX(), p.getY());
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
     * 광선이 높이 0인 땅에 닿는 위치 t를 구한다.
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
