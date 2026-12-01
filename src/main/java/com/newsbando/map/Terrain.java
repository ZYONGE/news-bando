package com.newsbando.map;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 3D 지도의 지형: 한반도 판의 높이와 해안선 (D-028, D-030, D-032).
 * <ul>
 *   <li>고도 원본은 NOAA ETOPO 2022를 30초 간격으로 줄이고 다듬은 {@code terrain.bin}이다 (만드는 도구: {@code tools/map/TerrainBuilder.java})</li>
 *   <li>높이는 <b>화면 px</b>로 돌려준다: 가장 높은 곳이 확대·축소와 상관없이 늘 {@link #PEAK_PX}만큼 솟는다 (D-032, 화면 기준 고정 과장)</li>
 *   <li>육지는 바다 위로 {@link #THICKNESS_PX} 두께의 판으로 솟고, 옆면 위쪽 모서리는 {@link #EDGE_RADIUS_PX} 반지름으로 둥글다</li>
 *   <li>지도 밖 육지(중국·일본 등)는 지도 경계 밖이라 높이를 0으로 지운다 (2D 지도에서 바다 색인 곳)</li>
 *   <li>멀리서 볼 때 쓰도록 2배씩 줄인 높이 단계(밉맵)를 미리 만든다</li>
 * </ul>
 * 높이 격자 좌표: 열 = (경도 − 서쪽 끝) / 칸 크기 − 0.5, 행 = (북쪽 끝 − 위도) / 칸 크기 − 0.5 (칸 가운데가 정수).
 */
public final class Terrain {

    /** 가장 높은 곳이 판 윗면에서 솟는 높이 (화면 px, D-032) */
    static final double PEAK_PX = 120;
    /** 육지 판의 두께 (화면 px, D-032 사용자 결정) */
    static final double THICKNESS_PX = 56;
    /** 판 옆면 위쪽 모서리를 둥글게 깎는 반지름 (화면 px) */
    static final double EDGE_RADIUS_PX = 14;
    private static final int MIN_LEVEL_SIZE = 8;   // 줄인 단계가 이보다 작아지면 그만 줄인다

    /**
     * 한 단계의 높이 격자.
     *
     * @param meters 높이 (m), 북쪽 행부터 서→동
     * @param cols   열 수
     * @param rows   행 수
     * @param cell   칸 크기 (도)
     */
    private record Grid(float[] meters, int cols, int rows, double cell) {
    }

    private final double west;
    private final double north;
    private final List<Grid> levels;
    private final boolean[] land;     // 가장 세밀한 격자의 칸별 육지 여부 (지형 위 지점 찾기용)
    private final double pxPerMeter;
    private final List<Coastline> coasts;

    /**
     * 읽은 높이로 지형을 만든다.
     *
     * @param base   원래 해상도의 격자
     * @param land   칸별 육지 여부
     * @param west   서쪽 끝 경도
     * @param north  북쪽 끝 위도
     * @param coasts 단계별 해안선 (0~3)
     */
    private Terrain(Grid base, boolean[] land, double west, double north, List<Coastline> coasts) {
        this.west = west;
        this.north = north;
        this.land = land;
        this.coasts = coasts;
        this.levels = new ArrayList<>(List.of(base));
        float max = 1;
        for (float m : base.meters()) {
            max = Math.max(max, m);
        }
        this.pxPerMeter = PEAK_PX / max;
        Grid g = base;
        while (g.cols() / 2 >= MIN_LEVEL_SIZE && g.rows() / 2 >= MIN_LEVEL_SIZE) {
            g = halve(g);
            levels.add(g);
        }
    }

    /**
     * JAR 안의 고도 파일을 읽고, 지도 지역 밖의 높이를 0으로 지우고, 단계별 해안선을 찾는다 (시작 불러오기 스레드에서 부른다).
     *
     * @param path   클래스패스 경로 (예: "/data/map/terrain.bin")
     * @param layers 단계별 지도 레이어
     * @return 지형
     * @throws IOException 파일이 없거나 읽지 못한 경우
     */
    public static Terrain load(String path, MapLayers layers) throws IOException {
        InputStream raw = Terrain.class.getResourceAsStream(path);
        if (raw == null) {
            throw new FileNotFoundException(path + " 파일이 없습니다");
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(raw))) {
            int cols = in.readInt();
            int rows = in.readInt();
            double west = in.readDouble();
            double north = in.readDouble();
            double cell = in.readDouble();
            float[] meters = new float[cols * rows];
            for (int i = 0; i < meters.length; i++) {
                meters[i] = in.readShort();
            }
            boolean[] land = landMask(cols, rows, west, north, cell, layers.gu());
            for (int i = 0; i < meters.length; i++) {
                if (!land[i]) {
                    meters[i] = 0;
                }
            }
            List<Coastline> coasts = new ArrayList<>();
            for (int level = 0; level < 4; level++) {
                coasts.add(new Coastline(layers.layer(level)));
            }
            return new Terrain(new Grid(meters, cols, rows, cell), land, west, north, coasts);
        }
    }

    /**
     * 칸마다 지도 지역 안(육지)인지 구한다. 지역들을 칸 크기의 흑백 그림(지도 좌표)으로 칠해 두고 칸 가운데를 찾아본다.
     *
     * @param cols    열 수
     * @param rows    행 수
     * @param west    서쪽 끝 경도
     * @param north   북쪽 끝 위도
     * @param cell    칸 크기 (도)
     * @param regions 육지로 볼 지역들 (가장 세밀한 3단계 레이어)
     * @return 칸별 육지 여부
     */
    private static boolean[] landMask(int cols, int rows, double west, double north, double cell,
                                      List<MapRegion> regions) {
        double unit = Math.toRadians(cell);   // 그림 한 픽셀 = 경도 한 칸
        double xMin = Math.toRadians(west);
        double yMin = GeoJsonReader.project(west, north).getY();
        double yMax = GeoJsonReader.project(west, north - rows * cell).getY();
        int height = (int) Math.ceil((yMax - yMin) / unit) + 1;
        BufferedImage mask = new BufferedImage(cols, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = mask.createGraphics();
        try {
            g.setColor(Color.WHITE);
            AffineTransform at = AffineTransform.getScaleInstance(1 / unit, 1 / unit);
            at.translate(-xMin, -yMin);
            for (MapRegion r : regions) {
                g.fill(at.createTransformedShape(r.shape()));
            }
        } finally {
            g.dispose();
        }
        Raster pixels = mask.getRaster();
        boolean[] land = new boolean[cols * rows];
        for (int r = 0; r < rows; r++) {
            Point2D p = GeoJsonReader.project(west, north - (r + 0.5) * cell);
            int y = Math.min(height - 1, (int) ((p.getY() - yMin) / unit));
            for (int c = 0; c < cols; c++) {
                land[r * cols + c] = pixels.getSample(c, y, 0) != 0;
            }
        }
        return land;
    }

    /**
     * 격자를 가로·세로 절반으로 줄인다 (2×2칸 평균).
     *
     * @param g 줄일 격자
     * @return 절반 격자
     */
    private static Grid halve(Grid g) {
        int cols = g.cols() / 2;
        int rows = g.rows() / 2;
        float[] out = new float[cols * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = 2 * r * g.cols() + 2 * c;
                out[r * cols + c] = (g.meters()[i] + g.meters()[i + 1]
                        + g.meters()[i + g.cols()] + g.meters()[i + g.cols() + 1]) / 4;
            }
        }
        return new Grid(out, cols, rows, g.cell() * 2);
    }

    /**
     * 단계의 해안선을 돌려준다.
     *
     * @param level 지도 단계 0~3
     * @return 해안선
     */
    Coastline coast(int level) {
        return coasts.get(level);
    }

    /**
     * 지도 좌표 간격에 맞는 높이 단계를 고른다. 칸이 간격보다 크지 않은 가장 거친 단계다.
     *
     * @param step 지도 좌표 간격
     * @return 단계 번호 (0이 가장 세밀함)
     */
    int levelFor(double step) {
        double cell = Math.toRadians(levels.get(0).cell());
        int level = (int) Math.floor(Math.log(step / cell) / Math.log(2));
        return Math.max(0, Math.min(levels.size() - 1, level));
    }

    /**
     * 지도 좌표 x를 높이 격자의 열 좌표로 바꾼다.
     *
     * @param x     지도 좌표 x (경도, 라디안)
     * @param level 높이 단계
     * @return 열 좌표 (소수)
     */
    double colAt(double x, int level) {
        return (Math.toDegrees(x) - west) / levels.get(level).cell() - 0.5;
    }

    /**
     * 지도 좌표 y를 높이 격자의 행 좌표로 바꾼다.
     *
     * @param y     지도 좌표 y (메르카토르)
     * @param level 높이 단계
     * @return 행 좌표 (소수)
     */
    double rowAt(double y, int level) {
        double lat = Math.toDegrees(Math.atan(Math.sinh(-y)));
        return (north - lat) / levels.get(level).cell() - 0.5;
    }

    /**
     * 격자 좌표의 지형 기복을 둘레 네 칸에서 이어 구한다 (쌍선형 보간). 격자 밖은 0이다.
     *
     * @param col   열 좌표
     * @param row   행 좌표
     * @param level 높이 단계
     * @return 판 윗면에서 솟은 높이 (화면 px)
     */
    double reliefAt(double col, double row, int level) {
        Grid g = levels.get(level);
        if (col < 0 || row < 0 || col > g.cols() - 1 || row > g.rows() - 1) {
            return 0;
        }
        int c = Math.min((int) col, g.cols() - 2);
        int r = Math.min((int) row, g.rows() - 2);
        double fc = col - c;
        double fr = row - r;
        int i = r * g.cols() + c;
        float[] m = g.meters();
        double top = m[i] + (m[i + 1] - m[i]) * fc;
        double bottom = m[i + g.cols()] + (m[i + g.cols() + 1] - m[i + g.cols()]) * fc;
        return (top + (bottom - top) * fr) * pxPerMeter;
    }

    /**
     * 지도 좌표 한 점이 육지(판 위)인지 알려 준다 (화면 점에서 지형을 찾을 때 쓴다, 고도 격자 한 칸 단위).
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     * @return 육지면 true
     */
    boolean isLand(double x, double y) {
        Grid g = levels.get(0);
        int c = (int) Math.round(colAt(x, 0));
        int r = (int) Math.round(rowAt(y, 0));
        return c >= 0 && r >= 0 && c < g.cols() && r < g.rows() && land[r * g.cols() + c];
    }

    /**
     * 가장 높은 곳의 높이 (화면 점에서 지형을 찾을 때 시작 높이로 쓴다).
     *
     * @return 높이 (화면 px)
     */
    double maxHeight() {
        return THICKNESS_PX + PEAK_PX;
    }
}
