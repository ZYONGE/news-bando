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
import java.util.Arrays;
import java.util.List;

/**
 * 3D 지도의 한반도 모형: 고정된 덩어리 하나 (D-028, D-030, D-034).
 * <p>
 * 모형의 높이 = (<b>바탕</b> + <b>큰 흐름의 기복</b>) × <b>해안 경사</b>다. 모형은 하나로 고정되어 있고 높이도 지도 좌표라,
 * 확대·기울이기는 같은 모형을 다른 거리·각도에서 보는 것뿐이다.
 * <ul>
 *   <li><b>바탕</b>: 내륙의 두께 {@link #THICKNESS_M}</li>
 *   <li><b>해안 경사</b>: 해안에서 0으로 시작해 안쪽으로 {@link #RAMP_M}만큼 들어가며 1까지 둥글게 오른다. 바탕과 기복에 함께 곱해
 *       모든 해안이 바다 높이에서 자연스럽게 솟고(옆면을 세우지 않음), 작은 섬은 가운데가 솟은 둥근 언덕이 된다</li>
 *   <li><b>기복</b>: 고도(NOAA ETOPO 2022를 30초 간격으로 줄인 {@code terrain.bin})를 약 15km 폭으로 크게 흐려 작은 굴곡은 없애고
 *       동고서저 같은 큰 흐름만 남긴 뒤, 실제의 {@link #HEIGHT_SCALE}배로 과장한다</li>
 *   <li>지도 밖 육지(중국·일본 등)는 바다처럼 0이다 (2D 지도에서 바다 색인 곳)</li>
 *   <li>멀리서 볼 때 쓰도록 2배씩 줄인 높이 단계(밉맵)와, 단계마다 칸별 경사 음영(북서쪽 빛)을 미리 만든다</li>
 * </ul>
 * 높이 격자 좌표: 열 = (경도 − 서쪽 끝) / 칸 크기 − 0.5, 행 = (북쪽 끝 − 위도) / 칸 크기 − 0.5 (칸 가운데가 정수).
 */
public final class Terrain {

    /** 기복(큰 흐름) 과장 배율 (D-034) */
    static final double HEIGHT_SCALE = 30;
    /** 내륙 바탕의 높이 (m, 과장 없음). 1000×800 창의 남한 화면에서 약 30px */
    static final double THICKNESS_M = 25_000;
    /** 해안에서 바탕이 다 솟을 때까지의 거리 (m) */
    static final double RAMP_M = 50_000;
    /** 기복을 흐리는 상자 평균의 반지름 (칸, 30초 칸 약 0.9km). 3번 되풀이해 표준편차 약 15km의 흐림이 된다 */
    private static final int BLUR_RADIUS = 16;
    private static final int BLUR_PASSES = 3;
    private static final double EARTH_RADIUS_M = 6_371_000;
    /** 1m가 지도 좌표로 얼마인지 (메르카토르는 위도마다 다르나, 판이 고르게 솟도록 한반도 가운데 북위 37.5°로 고정) */
    private static final double UNITS_PER_METER = Math.cosh(GeoJsonReader.project(0, 37.5).getY()) / EARTH_RADIUS_M;
    private static final double METERS_PER_DEG = 111_320;   // 위도 1°의 길이 (경도 1°는 여기에 cos(위도))
    // 빛 방향 (북서쪽 위 45°): x 동쪽, y 남쪽, z 위
    private static final double LIGHT_X = -0.5;
    private static final double LIGHT_Y = -0.5;
    private static final double LIGHT_Z = Math.sqrt(0.5);
    private static final double SHADE_STRENGTH = 0.9;   // 경사 음영 세기
    private static final double SHADE_MIN = 0.6;
    private static final double SHADE_MAX = 1.25;
    private static final int MIN_LEVEL_SIZE = 8;   // 줄인 단계가 이보다 작아지면 그만 줄인다
    /** 해안 거리를 다듬는 상자 평균 반지름 (칸). 격자 모양 거리 변환의 계단이 음영에 지그재그로 보이지 않게 한다 */
    private static final int COAST_SMOOTH_RADIUS = 6;
    private static final int COAST_SMOOTH_PASSES = 3;
    /**
     * 해안선(높이가 0이 되는 곳)을 정하는 부호 있는 거리(육지 +, 바다 −)를 다듬는 상자 평균 반지름 (칸).
     * 고도 격자의 육지 칸 경계를 그대로 쓰면 해안 높이가 계단 모양으로 끊겨 음영이 톱니처럼 보인다 (D-037)
     */
    private static final int SHORE_SMOOTH_RADIUS = 3;
    /** 해안선에서 높이가 0부터 부드럽게 오르기 시작하는 폭 (m) */
    private static final double SHORE_M = 8_000;
    /** 카메라가 바라보는 높이를 구할 때 쓰는 거친 높이 단계 (칸 약 14km: 화면 가운데가 옮겨 가도 천천히 바뀐다) */
    private static final int PIVOT_LEVEL = 4;

    /**
     * 한 단계의 높이 격자.
     *
     * @param height 모형 높이 (지도 좌표), 북쪽 행부터 서→동
     * @param shade  칸별 음영 (색에 곱할 값, 평평하면 1)
     * @param cols   열 수
     * @param rows   행 수
     * @param cell   칸 크기 (도)
     */
    private record Grid(float[] height, float[] shade, int cols, int rows, double cell) {
    }

    private final double west;
    private final double north;
    private final List<Grid> levels;
    private final double maxHeight;

    /**
     * 모형 높이로 지형을 만든다.
     *
     * @param height 원래 해상도의 모형 높이 (지도 좌표)
     * @param cols   열 수
     * @param rows   행 수
     * @param cell   칸 크기 (도)
     * @param west   서쪽 끝 경도
     * @param north  북쪽 끝 위도
     */
    private Terrain(float[] height, int cols, int rows, double cell, double west, double north) {
        this.west = west;
        this.north = north;
        float max = 0;
        for (float h : height) {
            max = Math.max(max, h);
        }
        this.maxHeight = max;
        this.levels = new ArrayList<>();
        Grid g = grid(height, cols, rows, cell, north);
        levels.add(g);
        while (g.cols() / 2 >= MIN_LEVEL_SIZE && g.rows() / 2 >= MIN_LEVEL_SIZE) {
            g = halve(g, north);
            levels.add(g);
        }
    }

    /**
     * JAR 안의 고도 파일을 읽어 모형을 만든다 (시작 불러오기 스레드에서 부른다).
     *
     * @param path   클래스패스 경로 (예: "/data/map/terrain.bin")
     * @param layers 단계별 지도 레이어 (가장 세밀한 3단계 레이어를 육지로 본다)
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
            float[] inland = coastDistance(land, cols, rows, north, cell);
            float[] coast = inland;
            for (int i = 0; i < COAST_SMOOTH_PASSES; i++) {
                coast = blur(coast, cols, rows, COAST_SMOOTH_RADIUS);
            }
            float[] shore = shoreDistance(inland, land, cols, rows, north, cell);
            for (int i = 0; i < meters.length; i++) {
                meters[i] = land[i] ? meters[i] : 0;
            }
            for (int i = 0; i < BLUR_PASSES; i++) {
                meters = blur(meters, cols, rows, BLUR_RADIUS);
            }
            float[] height = new float[cols * rows];
            for (int i = 0; i < height.length; i++) {
                if (shore[i] > 0) {
                    height[i] = (float) (edge(shore[i]) * ramp(coast[i])
                            * (THICKNESS_M + meters[i] * HEIGHT_SCALE) * UNITS_PER_METER);
                }
            }
            return new Terrain(height, cols, rows, cell, west, north);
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
     * @param regions 육지로 볼 지역들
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
     * 육지 칸마다 가장 가까운 바다까지의 거리를 구한다 (m). 이웃 8칸으로 앞뒤 두 번 훑는 거리 변환이다 (오차 수 %).
     * 바다와 맞닿은 칸은 칸 반 개 거리(해안선이 칸 가장자리에 있다고 봄)에서 시작한다.
     *
     * @param land  칸별 육지 여부
     * @param cols  열 수
     * @param rows  행 수
     * @param north 북쪽 끝 위도
     * @param cell  칸 크기 (도)
     * @return 칸별 거리 (m), 바다는 0
     */
    private static float[] coastDistance(boolean[] land, int cols, int rows, double north, double cell) {
        float[] d = new float[cols * rows];
        Arrays.fill(d, Float.MAX_VALUE / 2);
        double dy = cell * METERS_PER_DEG;
        for (int i = 0; i < d.length; i++) {
            if (!land[i]) {
                d[i] = (float) (-dy / 2);   // 바다 칸: 이웃 육지가 칸 반 개 거리에서 시작하도록
            }
        }
        for (int pass = 0; pass < 2; pass++) {
            boolean forward = pass == 0;
            for (int rr = 0; rr < rows; rr++) {
                int r = forward ? rr : rows - 1 - rr;
                int pr = forward ? r - 1 : r + 1;   // 이미 훑은 쪽 행
                double dx = dy * Math.cos(Math.toRadians(north - (r + 0.5) * cell));
                double diag = Math.hypot(dx, dy);
                for (int cc = 0; cc < cols; cc++) {
                    int c = forward ? cc : cols - 1 - cc;
                    int pc = forward ? c - 1 : c + 1;
                    int i = r * cols + c;
                    if (!land[i]) {
                        continue;
                    }
                    double best = d[i];
                    if (pc >= 0 && pc < cols) {
                        best = Math.min(best, d[r * cols + pc] + dx);
                    }
                    if (pr >= 0 && pr < rows) {
                        best = Math.min(best, d[pr * cols + c] + dy);
                        if (pc >= 0 && pc < cols) {
                            best = Math.min(best, d[pr * cols + pc] + diag);
                        }
                        int nc = forward ? c + 1 : c - 1;
                        if (nc >= 0 && nc < cols) {
                            best = Math.min(best, d[pr * cols + nc] + diag);
                        }
                    }
                    d[i] = (float) best;
                }
            }
        }
        for (int i = 0; i < d.length; i++) {
            d[i] = Math.max(0, d[i]);
        }
        return d;
    }

    /**
     * 해안선까지의 부호 있는 거리(육지 +, 바다 −)를 구해 조금 다듬는다. 0이 되는 곳이 격자 칸 경계가 아닌 매끄러운 곡선이 된다.
     *
     * @param inland 육지 칸의 바다까지 거리 (바다 칸은 0)
     * @param land   칸별 육지 여부
     * @param cols   열 수
     * @param rows   행 수
     * @param north  북쪽 끝 위도
     * @param cell   칸 크기 (도)
     * @return 칸별 부호 있는 거리 (m)
     */
    private static float[] shoreDistance(float[] inland, boolean[] land, int cols, int rows, double north, double cell) {
        boolean[] sea = new boolean[land.length];
        for (int i = 0; i < land.length; i++) {
            sea[i] = !land[i];
        }
        float[] offshore = coastDistance(sea, cols, rows, north, cell);
        float[] signed = new float[land.length];
        for (int i = 0; i < signed.length; i++) {
            signed[i] = inland[i] - offshore[i];
        }
        for (int i = 0; i < 3; i++) {
            signed = blur(signed, cols, rows, SHORE_SMOOTH_RADIUS);
        }
        return signed;
    }

    /**
     * 해안선 가까이에서 높이를 0부터 부드럽게 올리는 비율 (해안선 0 → {@link #SHORE_M} 안쪽 1, 매끄러운 S자).
     *
     * @param shore 해안선까지 부호 있는 거리 (m)
     * @return 0~1
     */
    private static double edge(double shore) {
        double t = Math.max(0, Math.min(1, shore / SHORE_M));
        return t * t * (3 - 2 * t);
    }

    /**
     * 해안에서의 거리에 따른 경사 비율. 해안(0)에서 오르기 시작해 {@link #RAMP_M}에서 1로 평평해진다 (사인 곡선의 4분의 1).
     * 반지름이 수 km인 섬은 가운데가 솟은 반구에 가까운 언덕이 된다.
     *
     * @param distance 해안까지 거리 (m)
     * @return 0~1
     */
    private static double ramp(double distance) {
        return Math.sin(Math.PI / 2 * Math.min(distance, RAMP_M) / RAMP_M);
    }

    /**
     * 가로·세로로 상자 평균을 한 번씩 낸다 (가장자리는 있는 칸만).
     *
     * @param v      값
     * @param cols   열 수
     * @param rows   행 수
     * @param radius 상자 반지름 (칸)
     * @return 흐린 값
     */
    private static float[] blur(float[] v, int cols, int rows, int radius) {
        float[] tmp = new float[v.length];
        for (int r = 0; r < rows; r++) {
            boxLine(v, tmp, r * cols, 1, cols, radius);
        }
        float[] out = new float[v.length];
        for (int c = 0; c < cols; c++) {
            boxLine(tmp, out, c, cols, rows, radius);
        }
        return out;
    }

    /**
     * 한 줄(행이나 열)에 상자 평균을 낸다. 누적 합을 밀어 가며 칸마다 한 번에 구한다.
     *
     * @param in     입력
     * @param out    결과
     * @param start  줄의 첫 칸 순번
     * @param stride 다음 칸까지의 순번 차
     * @param n      줄의 칸 수
     * @param radius 상자 반지름
     */
    private static void boxLine(float[] in, float[] out, int start, int stride, int n, int radius) {
        double sum = 0;
        int count = 0;
        for (int i = 0; i < Math.min(radius, n); i++) {
            sum += in[start + i * stride];
            count++;
        }
        for (int i = 0; i < n; i++) {
            int add = i + radius;
            int drop = i - radius - 1;
            if (add < n) {
                sum += in[start + add * stride];
                count++;
            }
            if (drop >= 0) {
                sum -= in[start + drop * stride];
                count--;
            }
            out[start + i * stride] = (float) (sum / count);
        }
    }

    /**
     * 높이로 격자를 만들고 칸별 음영을 구한다. 이웃 칸과의 높이 차로 경사를 구해 빛 방향과 비교한다.
     *
     * @param height 모형 높이 (지도 좌표)
     * @param cols   열 수
     * @param rows   행 수
     * @param cell   칸 크기 (도)
     * @param north  북쪽 끝 위도
     * @return 격자
     */
    private static Grid grid(float[] height, int cols, int rows, double cell, double north) {
        float[] shade = new float[height.length];
        double dx = Math.toRadians(cell);   // 가로 한 칸 (지도 좌표)
        for (int r = 0; r < rows; r++) {
            double dy = dx / Math.cos(Math.toRadians(north - (r + 0.5) * cell));   // 메르카토르 세로 한 칸
            int t = Math.max(0, r - 1);
            int b = Math.min(rows - 1, r + 1);
            for (int c = 0; c < cols; c++) {
                int l = Math.max(0, c - 1);
                int rt = Math.min(cols - 1, c + 1);
                double gx = (height[r * cols + rt] - height[r * cols + l]) / ((rt - l) * dx);
                double gy = (height[b * cols + c] - height[t * cols + c]) / ((b - t) * dy);
                double dot = (-gx * LIGHT_X - gy * LIGHT_Y + LIGHT_Z) / Math.sqrt(gx * gx + gy * gy + 1);
                shade[r * cols + c] = (float) Math.max(SHADE_MIN, Math.min(SHADE_MAX, 1 + SHADE_STRENGTH * (dot - LIGHT_Z)));
            }
        }
        return new Grid(height, shade, cols, rows, cell);
    }

    /**
     * 격자를 가로·세로 절반으로 줄인다 (2×2칸 평균).
     *
     * @param g     줄일 격자
     * @param north 북쪽 끝 위도
     * @return 절반 격자
     */
    private static Grid halve(Grid g, double north) {
        int cols = g.cols() / 2;
        int rows = g.rows() / 2;
        float[] out = new float[cols * rows];
        float[] h = g.height();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int i = 2 * r * g.cols() + 2 * c;
                out[r * cols + c] = (h[i] + h[i + 1] + h[i + g.cols()] + h[i + g.cols() + 1]) / 4;
            }
        }
        return grid(out, cols, rows, g.cell() * 2, north);
    }

    /**
     * 길이(m)를 지도 좌표 길이로 바꾼다 (한반도 가운데 북위 37.5° 기준).
     *
     * @param meters 길이 (m)
     * @return 지도 좌표 길이
     */
    static double units(double meters) {
        return meters * UNITS_PER_METER;
    }

    /**
     * 내륙 바탕 높이를 돌려준다.
     *
     * @return 높이 (지도 좌표)
     */
    double thickness() {
        return THICKNESS_M * UNITS_PER_METER;
    }

    /**
     * 카메라가 바라볼 높이: 화면 가운데 땅의 높이를 거친 높이 단계에서 구한다. 거칠게 구해 화면을 옮겨도 천천히 부드럽게 바뀌고,
     * 해안 가까이처럼 낮은 곳을 볼 때도 카메라가 땅 위를 중심으로 돈다.
     *
     * @param x 화면 가운데 지도 좌표 x
     * @param y 화면 가운데 지도 좌표 y
     * @return 높이 (지도 좌표)
     */
    double pivotAt(double x, double y) {
        int level = Math.min(PIVOT_LEVEL, levels.size() - 1);
        return heightAt(colAt(x, level), rowAt(y, level), level);
    }

    /**
     * 한 점 둘레(반지름 안)에서 가장 높은 곳을 구한다 (최대 확대를 정할 때 쓴다).
     *
     * @param x      지도 좌표 x
     * @param y      지도 좌표 y
     * @param radius 반지름 (지도 좌표)
     * @return 높이 (지도 좌표)
     */
    double maxNear(double x, double y, double radius) {
        Grid g = levels.get(0);
        int c0 = Math.max(0, (int) Math.floor(colAt(x - radius, 0)));
        int c1 = Math.min(g.cols() - 1, (int) Math.ceil(colAt(x + radius, 0)));
        int r0 = Math.max(0, (int) Math.floor(rowAt(y - radius, 0)));
        int r1 = Math.min(g.rows() - 1, (int) Math.ceil(rowAt(y + radius, 0)));
        float max = 0;
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                max = Math.max(max, g.height()[r * g.cols() + c]);
            }
        }
        return max;
    }

    /**
     * 가장 높은 곳의 높이.
     *
     * @return 높이 (지도 좌표)
     */
    double maxHeight() {
        return maxHeight;
    }

    /**
     * 카메라가 바라보는 높이 위로 가장 높이 솟은 곳 (최대 확대를 정할 때 쓴다).
     *
     * @return 높이 (지도 좌표)
     */
    double maxRelief() {
        return Math.max(maxHeight - thickness(), thickness() * 0.1);
    }

    /**
     * 높이 단계의 열 수.
     *
     * @param level 높이 단계
     * @return 열 수
     */
    int cols(int level) {
        return levels.get(level).cols();
    }

    /**
     * 높이 단계의 행 수.
     *
     * @param level 높이 단계
     * @return 행 수
     */
    int rows(int level) {
        return levels.get(level).rows();
    }

    /**
     * 높이 단계의 열 가운데 지도 좌표 x.
     *
     * @param col   열
     * @param level 높이 단계
     * @return 지도 좌표 x
     */
    double cellX(int col, int level) {
        return Math.toRadians(west + (col + 0.5) * levels.get(level).cell());
    }

    /**
     * 높이 단계의 행 가운데 지도 좌표 y.
     *
     * @param row   행
     * @param level 높이 단계
     * @return 지도 좌표 y
     */
    double cellY(int row, int level) {
        return GeoJsonReader.project(0, north - (row + 0.5) * levels.get(level).cell()).getY();
    }

    /**
     * 높이 단계의 칸 하나의 모형 높이.
     *
     * @param col   열
     * @param row   행
     * @param level 높이 단계
     * @return 높이 (지도 좌표)
     */
    double cellHeight(int col, int row, int level) {
        Grid g = levels.get(level);
        return g.height()[row * g.cols() + col];
    }

    /**
     * 높이 단계의 칸 하나의 음영.
     *
     * @param col   열
     * @param row   행
     * @param level 높이 단계
     * @return 색에 곱할 값
     */
    double cellShade(int col, int row, int level) {
        Grid g = levels.get(level);
        return g.shade()[row * g.cols() + col];
    }

    /**
     * 높이 단계 수를 돌려준다.
     *
     * @return 단계 수
     */
    int levelCount() {
        return levels.size();
    }

    /**
     * 지도 좌표 간격에 맞는 높이 단계를 소수로 고른다. 정수 부분 단계와 다음 단계를 소수 부분만큼 섞어 쓰면
     * 확대·축소할 때 단계가 바뀌는 곳에서 모양이 튀지 않는다.
     *
     * @param step 지도 좌표 간격
     * @return 단계 (0이 가장 세밀함, 0 ~ 단계 수 − 1)
     */
    double levelFor(double step) {
        double cell = Math.toRadians(levels.get(0).cell());
        double level = Math.log(step / cell) / Math.log(2);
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
     * 격자 좌표의 모형 높이를 둘레 네 칸에서 이어 구한다 (쌍선형 보간). 격자 밖은 0(바다)이다.
     *
     * @param col   열 좌표
     * @param row   행 좌표
     * @param level 높이 단계
     * @return 높이 (지도 좌표)
     */
    double heightAt(double col, double row, int level) {
        Grid g = levels.get(level);
        return interpolate(g.height(), g, col, row, 0);
    }

    /**
     * 격자 좌표의 음영을 둘레 네 칸에서 이어 구한다. 격자 밖은 1(평평)이다.
     *
     * @param col   열 좌표
     * @param row   행 좌표
     * @param level 높이 단계
     * @return 색에 곱할 값
     */
    double shadeAt(double col, double row, int level) {
        Grid g = levels.get(level);
        return interpolate(g.shade(), g, col, row, 1);
    }

    /**
     * 칸 값 배열에서 격자 좌표의 값을 쌍선형 보간으로 구한다.
     *
     * @param values  칸 값 (격자 크기)
     * @param g       격자
     * @param col     열 좌표
     * @param row     행 좌표
     * @param outside 격자 밖의 값
     * @return 보간한 값
     */
    private static double interpolate(float[] values, Grid g, double col, double row, double outside) {
        if (col < 0 || row < 0 || col > g.cols() - 1 || row > g.rows() - 1) {
            return outside;
        }
        int c = Math.min((int) col, g.cols() - 2);
        int r = Math.min((int) row, g.rows() - 2);
        double fc = col - c;
        double fr = row - r;
        int i = r * g.cols() + c;
        double top = values[i] + (values[i + 1] - values[i]) * fc;
        double bottom = values[i + g.cols()] + (values[i + g.cols() + 1] - values[i + g.cols()]) * fc;
        return top + (bottom - top) * fr;
    }
}
