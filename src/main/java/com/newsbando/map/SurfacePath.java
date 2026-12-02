package com.newsbando.map;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;

/**
 * 지도 좌표의 경계를 모형 겉면 위 점들로 잘게 나눠 화면 좌표의 선으로 만든다 ({@link #project}).
 */
final class SurfacePath {
    private final Path2D out = new Path2D.Double(Path2D.WIND_EVEN_ODD);
    private final TerrainRenderer renderer;
    private final Camera cam;
    private final boolean outline;
    private final double step;
    private final double[] p = new double[3];
    private double startX;
    private double startY;
    private double lastX;
    private double lastY;
    /** 지금 선이 이어지고 있는지 (끊긴 뒤 다음 점은 moveTo로 시작) */
    private boolean open;

    /**
     * 지역 경계를 모형 겉면에 올려 화면에 투영한다. 경계의 각 마디를 모형 격자 칸의 절반보다 잘게 나눠 점마다 겉면 높이에 올리므로,
     * 선이 산을 가로질러 뚫거나 떠 있지 않고 겉면을 그대로 따라간다. 카메라 뒤로 가는 점은 건너뛴다.
     * 선({@code outline})으로 쓸 때는 산 뒤에 가려진 부분도 뺀다 (채우기는 이어진 도형이어야 하므로 빼지 않는다).
     *
     * @param renderer 겉면 높이와 가려짐을 아는 지형 렌더러 (이번 프레임의 깊이를 칠해 둔 상태)
     * @param cam      카메라
     * @param shape    지도 좌표의 도형
     * @param outline  선으로 그릴 것이면 true (가려진 부분을 끊음), 채울 것이면 false
     * @return 화면 좌표의 도형
     */
    static Shape project(TerrainRenderer renderer, Camera cam, Shape shape, boolean outline) {
        SurfacePath path = new SurfacePath(renderer, cam, outline);
        double[] c = new double[6];
        for (PathIterator it = shape.getPathIterator(null); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> path.moveTo(c[0], c[1]);
                case PathIterator.SEG_CLOSE -> path.close();
                default -> path.lineTo(c[0], c[1]);
            }
        }
        return path.out;
    }

    /**
     * 투영 도구를 만든다.
     *
     * @param renderer 지형 렌더러
     * @param cam      카메라
     * @param outline  가려진 부분을 끊을지
     */
    private SurfacePath(TerrainRenderer renderer, Camera cam, boolean outline) {
        this.renderer = renderer;
        this.cam = cam;
        this.outline = outline;
        this.step = renderer.cellSize() / 2;
    }

    /**
     * 새 고리를 시작한다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     */
    private void moveTo(double x, double y) {
        startX = x;
        startY = y;
        lastX = x;
        lastY = y;
        open = false;
        point(x, y);
    }

    /**
     * 마지막 점에서 (x, y)까지 잘게 나눠 잇는다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     */
    private void lineTo(double x, double y) {
        int n = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x - lastX), Math.abs(y - lastY)) / step));
        for (int i = 1; i <= n; i++) {
            double f = (double) i / n;
            point(lastX + (x - lastX) * f, lastY + (y - lastY) * f);
        }
        lastX = x;
        lastY = y;
    }

    /**
     * 고리를 닫는다: 첫 점까지 잇고, 채우기용이면 도형의 고리도 닫는다.
     */
    private void close() {
        lineTo(startX, startY);
        if (!outline && open) {
            out.closePath();
        }
        open = false;
    }

    /**
     * 겉면 위의 점 하나를 투영해 선에 더한다. 카메라 뒤이거나 (선일 때) 산 뒤에 가려졌으면 선을 끊는다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     */
    private void point(double x, double y) {
        boolean shown = cam.project(x, y, renderer.surfaceHeight(x, y), p)
                && (!outline || renderer.visible(p[0], p[1], p[2]));
        if (!shown) {
            open = false;
        } else if (open) {
            out.lineTo(p[0], p[1]);
        } else {
            out.moveTo(p[0], p[1]);
            open = true;
        }
    }
}
