package com.newsbando.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * 바다의 위도·경도 격자 (D-040). 격자는 바다 높이(0)에 놓여 모형과 함께 기울고 돈다.
 */
final class SeaGrid {
    private static final Color GRID = new Color(0x9cc3e4);       // 격자선 색
    private static final double GRID_COARSEST_DEG = 4;          // 가장 굵은 격자 간격 (도). 확대할수록 반씩 잘게 나뉜다
    private static final int GRID_LEVELS = 7;                   // 4° → 2° → … → 0.0625°
    private static final double GRID_FADE_FROM_PX = 24;         // 격자 간격이 이 화면 px보다 좁으면 보이지 않고
    private static final double GRID_FADE_TO_PX = 96;           // 이만큼 넓어지면 다 보인다 (그 사이는 서서히)
    private static final int GRID_ALPHA = 150;                  // 다 보일 때 불투명도
    private static final int GRID_SEGMENTS = 24;                // 격자선 하나를 나눠 투영하는 마디 수
    private static final Stroke LINE = new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    /**
     * 정적 메소드만 쓰므로 만들지 않는다.
     */
    private SeaGrid() {
    }

    /**
     * 바다에 위도·경도 격자를 그린다. 지역은 이 위에 그려 육지가 덮는다.
     * 간격이 다른 여러 격자를 화면에서의 간격에 따라 서서히 보이게 해, 확대·축소할 때 선이 갑자기 생기거나 사라지지 않는다.
     *
     * @param g2   그래픽 컨텍스트 (화면 px)
     * @param cam  카메라
     * @param area 그릴 지도 좌표 범위
     * @param k    지금 확대 배율 (화면 px / 지도 좌표)
     */
    static void paint(Graphics2D g2, Camera cam, Rectangle2D area, double k) {
        double west = Math.toDegrees(area.getMinX());
        double east = Math.toDegrees(area.getMaxX());
        double north = Math.toDegrees(Math.atan(Math.sinh(-area.getMinY())));
        double south = Math.toDegrees(Math.atan(Math.sinh(-area.getMaxY())));
        g2.setStroke(LINE);
        double step = GRID_COARSEST_DEG;
        for (int level = 0; level < GRID_LEVELS; level++, step /= 2) {
            double px = Math.toRadians(step) * k;   // 화면에서의 격자 간격 (가운데 기준)
            double t = (px - GRID_FADE_FROM_PX) / (GRID_FADE_TO_PX - GRID_FADE_FROM_PX);
            if (t <= 0) {
                break;   // 더 잘게 나눈 격자는 더 촘촘해 보이지 않는다
            }
            t = Math.min(1, t);
            g2.setColor(new Color(GRID.getRed(), GRID.getGreen(), GRID.getBlue(), (int) (GRID_ALPHA * t * t * (3 - 2 * t))));
            for (double lon = Math.ceil(west / step) * step; lon <= east; lon += step) {
                if (level == 0 || Math.abs(Math.IEEEremainder(lon, step * 2)) > 1e-9) {   // 굵은 격자와 겹치는 선은 한 번만
                    g2.draw(line(cam, lon, north, lon, south));
                }
            }
            for (double lat = Math.ceil(south / step) * step; lat <= north; lat += step) {
                if (level == 0 || Math.abs(Math.IEEEremainder(lat, step * 2)) > 1e-9) {
                    g2.draw(line(cam, west, lat, east, lat));
                }
            }
        }
    }

    /**
     * 경도·위도로 준 두 점 사이의 격자선을 바다 높이에 놓고 마디마다 투영한다. 카메라 뒤로 가는 마디는 건너뛴다.
     *
     * @param cam  카메라
     * @param lon0 시작 경도
     * @param lat0 시작 위도
     * @param lon1 끝 경도
     * @param lat1 끝 위도
     * @return 화면 좌표의 선
     */
    private static Shape line(Camera cam, double lon0, double lat0, double lon1, double lat1) {
        Path2D line = new Path2D.Double();
        double[] p = new double[3];
        boolean open = false;
        for (int i = 0; i <= GRID_SEGMENTS; i++) {
            double f = (double) i / GRID_SEGMENTS;
            Point2D w = GeoJsonReader.project(lon0 + (lon1 - lon0) * f, lat0 + (lat1 - lat0) * f);
            if (cam.project(w.getX(), w.getY(), 0, p)) {
                if (open) {
                    line.lineTo(p[0], p[1]);
                } else {
                    line.moveTo(p[0], p[1]);
                    open = true;
                }
            } else {
                open = false;
            }
        }
        return line;
    }
}
