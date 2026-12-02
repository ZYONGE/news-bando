package com.newsbando.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.JComponent;

/**
 * 지도 오른쪽 아래의 기울이기·돌리기 구체 (D-042, Windows 브랜치).
 * <p>
 * 지도와 따로 떨어진 작은 칸에 위도·경도 격자를 그린 구체를 두고, 구체를 누른 채 위아래로 끌면 기울이고(위로 = 더 기울어짐)
 * 좌우로 끌면 돌린다. 구체는 지도와 같은 기울기·방향으로 그려져(북극 = 지도의 위쪽, 빨간 경선 = 북쪽) 격자로 지금 각도를 가늠할 수 있다.
 * 각도는 직접 바꾸지 않고 {@link Listener}로 지도에 넘기며, 지도가 정한 각도를 {@link #show(double, double)}로 받아 그린다.
 */
final class TiltBall extends JComponent {

    /** 구체를 끌어 각도를 바꿀 때 부르는 대상 */
    interface Listener {

        /**
         * 새 기울기·방향을 넘긴다 (범위는 받는 쪽이 맞춘다).
         *
         * @param pitch   기울기 (라디안)
         * @param bearing 방향 (라디안)
         */
        void turn(double pitch, double bearing);
    }

    private static final int RADIUS = 44;                          // 구체 반지름 (px)
    private static final int PAD = 10;                             // 칸 안쪽 여백
    private static final int TEXT_H = 18;                          // 각도 글씨 줄 높이
    private static final double ANGLE_PER_PX = Math.toRadians(0.6); // 끌기 1px당 각도
    private static final int GRID_STEP_DEG = 30;                   // 격자 간격 (도)
    private static final int SEGMENTS = 72;                        // 격자선 하나를 나누는 마디 수

    private static final Color CARD = new Color(255, 255, 255, 217);   // 조작 안내 상자와 같은 반투명 흰색
    private static final Color BALL_LIGHT = new Color(0xffffff);
    private static final Color BALL_DARK = new Color(0xa9cdea);
    private static final Color GRID = new Color(0x4f7ea8);
    private static final Color NORTH = new Color(0xd9534f);
    private static final Color OUTLINE = new Color(0x55707f);
    private static final Color TEXT = new Color(0x7a7266);
    private static final Stroke GRID_STROKE = new BasicStroke(1f);
    private static final Stroke NORTH_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private final Listener listener;
    private double pitch;
    private double bearing;
    private Point pressPoint;     // 구체를 누른 위치, 구체 밖을 눌렀으면 null
    private double pressPitch;
    private double pressBearing;

    /**
     * 구체를 만들고 마우스 끌기를 연결한다.
     *
     * @param listener 끌어서 바꾼 각도를 받을 대상
     */
    TiltBall(Listener listener) {
        this.listener = listener;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("구체를 끌어 지도 기울이기(위아래)·돌리기(좌우)");
        MouseAdapter mouse = new MouseAdapter() {
            /**
             * 구체 안을 눌렀으면 누른 위치와 그때의 각도를 기억한다.
             *
             * @param e 마우스 이벤트
             */
            @Override
            public void mousePressed(MouseEvent e) {
                boolean onBall = e.getPoint().distance(centerX(), centerY()) <= RADIUS;
                pressPoint = onBall ? e.getPoint() : null;
                pressPitch = pitch;
                pressBearing = bearing;
            }

            /**
             * 누른 곳에서 움직인 만큼 기울이고(위로 = 더 기울어짐) 돌린다(오른쪽 = 방향 각이 커짐).
             *
             * @param e 마우스 이벤트
             */
            @Override
            public void mouseDragged(MouseEvent e) {
                if (pressPoint != null) {
                    double dx = e.getX() - pressPoint.x;
                    double dy = e.getY() - pressPoint.y;
                    listener.turn(pressPitch - dy * ANGLE_PER_PX, pressBearing + dx * ANGLE_PER_PX);
                }
            }

            /**
             * 손을 떼면 끌기를 끝낸다.
             *
             * @param e 마우스 이벤트
             */
            @Override
            public void mouseReleased(MouseEvent e) {
                pressPoint = null;
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    /**
     * 지도의 지금 기울기·방향으로 구체를 다시 그린다.
     *
     * @param newPitch   기울기 (라디안)
     * @param newBearing 방향 (라디안)
     */
    void show(double newPitch, double newBearing) {
        if (newPitch != pitch || newBearing != bearing) {
            pitch = newPitch;
            bearing = newBearing;
            repaint();
        }
    }

    /**
     * 칸 크기 (구체 + 여백 + 각도 글씨 한 줄)를 돌려준다.
     *
     * @return 크기
     */
    @Override
    public Dimension getPreferredSize() {
        return new Dimension(2 * (RADIUS + PAD), 2 * (RADIUS + PAD) + TEXT_H);
    }

    /**
     * 구체 가운데 x를 돌려준다.
     *
     * @return x (px)
     */
    private double centerX() {
        return getWidth() / 2.0;
    }

    /**
     * 구체 가운데 y를 돌려준다.
     *
     * @return y (px)
     */
    private double centerY() {
        return PAD + RADIUS;
    }

    /**
     * 반투명 칸, 빛을 받은 구체, 위도·경도 격자(앞쪽 반만), 북쪽 경선, 각도 글씨를 그린다.
     *
     * @param g 그래픽 컨텍스트
     */
    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(CARD);
            g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 12, 12));

            double cx = centerX();
            double cy = centerY();
            Ellipse2D ball = new Ellipse2D.Double(cx - RADIUS, cy - RADIUS, 2 * RADIUS, 2 * RADIUS);
            g2.setPaint(new RadialGradientPaint(new Point2D.Double(cx - RADIUS * 0.35, cy - RADIUS * 0.4),
                    RADIUS * 1.4f, new float[] {0f, 1f}, new Color[] {BALL_LIGHT, BALL_DARK}));
            g2.fill(ball);

            g2.setStroke(GRID_STROKE);
            g2.setColor(GRID);
            for (int lat = -90 + GRID_STEP_DEG; lat < 90; lat += GRID_STEP_DEG) {
                g2.draw(gridLine(cx, cy, lat, true));
            }
            for (int lon = 0; lon < 360; lon += GRID_STEP_DEG) {
                if (lon != 270) {   // 270° = 북쪽 경선은 아래에서 따로 그린다
                    g2.draw(gridLine(cx, cy, lon, false));
                }
            }
            g2.setStroke(NORTH_STROKE);
            g2.setColor(NORTH);
            g2.draw(gridLine(cx, cy, 270, false));

            g2.setStroke(GRID_STROKE);
            g2.setColor(OUTLINE);
            g2.draw(ball);

            g2.setFont(getFont().deriveFont(11f));
            FontMetrics fm = g2.getFontMetrics();
            String text = String.format("기울기 %d° · 방향 %d°",
                    Math.round(Math.toDegrees(pitch)), Math.round(Math.toDegrees(bearing)) % 360);
            g2.setColor(TEXT);
            g2.drawString(text, (float) (cx - fm.stringWidth(text) / 2.0), (float) (cy + RADIUS + PAD / 2.0 + fm.getAscent()));
        } finally {
            g2.dispose();
        }
    }

    /**
     * 위도선(같은 위도) 또는 경선(같은 경도) 하나에서 보이는 앞쪽 부분만 선으로 만든다.
     *
     * @param cx       구체 가운데 x
     * @param cy       구체 가운데 y
     * @param deg      위도선이면 위도, 경선이면 경도 (도)
     * @param latitude 위도선이면 true, 경선이면 false
     * @return 선
     */
    private Path2D gridLine(double cx, double cy, int deg, boolean latitude) {
        Path2D path = new Path2D.Double();
        double[] p = new double[2];
        boolean drawing = false;
        int steps = latitude ? SEGMENTS : SEGMENTS / 2;
        for (int i = 0; i <= steps; i++) {
            double lat = latitude ? deg : -90 + 180.0 * i / steps;
            double lon = latitude ? 360.0 * i / steps : deg;
            boolean front = project(Math.toRadians(lat), Math.toRadians(lon), p);
            double x = cx + RADIUS * p[0];
            double y = cy + RADIUS * p[1];
            if (front && drawing) {
                path.lineTo(x, y);
            } else if (front) {
                path.moveTo(x, y);
            }
            drawing = front;
        }
        return path;
    }

    /**
     * 구체 위 한 점을 지도와 같은 기울기·방향으로 돌려 화면에 놓는다 ({@link Camera#project}와 같은 회전, 원근 없음).
     * 지도 좌표처럼 x = 동쪽, y = 남쪽, z = 위쪽이고, 경도 0°는 동쪽, 270°는 북쪽이다.
     *
     * @param lat 위도 (라디안, 북극 = 지도의 위쪽)
     * @param lon 경도 (라디안)
     * @param out 결과 {화면 x, 화면 y} (반지름 1 기준)
     * @return 보는 쪽(앞쪽)에 있으면 true
     */
    private boolean project(double lat, double lon, double[] out) {
        double c = Math.cos(lat);
        double x = c * Math.cos(lon);
        double y = c * Math.sin(lon);
        double z = Math.sin(lat);
        double sinB = Math.sin(bearing);
        double cosB = Math.cos(bearing);
        double sinP = Math.sin(pitch);
        double cosP = Math.cos(pitch);
        double u = x * cosB + y * sinB;
        double v = -x * sinB + y * cosB;
        out[0] = u;
        out[1] = v * cosP - z * sinP;
        return v * sinP + z * cosP >= 0;
    }
}
