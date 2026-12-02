package com.newsbando.map;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * 고정된 한반도 모형을 카메라로 보는 순수 Java 렌더러 (D-028: 라이브러리 없음, z-버퍼 / D-034, D-036: 움직이지 않는 모형 하나).
 * <ol>
 *   <li><b>모형</b>: 프로그램이 시작할 때 한반도 전체의 격자(높이 단계 {@link #MESH_LEVEL}, 칸 약 1.8km)를 한 번 만들고
 *       다시는 바꾸지 않는다. 확대·축소·기울이기·단계 이동은 카메라만 움직인다. 그래서 확대할 때 모양이 다시 잘리거나 튀지 않는다</li>
 *   <li><b>음영</b>: 프레임마다 그 격자를 투영해 픽셀마다 깊이를 비교하며(z-버퍼) 음영만 칠한다. 음영은 꼭짓점 사이를 부드럽게 잇는다</li>
 *   <li><b>색</b>: 지역 색·경계선은 {@link MapPanel}이 그 프레임의 화면 해상도로 선명하게 그린 그림(지역 경계를 모형 높이에 올려 투영)을
 *       받아, 음영을 곱해 합친다. 확대한 그림을 늘려 쓰지 않아 경계선이 흐려지거나 깨지지 않는다.
 *       음영을 먼저 칠하고({@link #shade}) 지역 그림을 나중에 합쳐({@link #compose}), 경계선을 그릴 때 이 프레임의 깊이로
 *       산 뒤에 가려진 부분을 뺄 수 있다({@link #visible})</li>
 * </ol>
 * 음영 칠하기와 합치기는 화면을 가로 띠로 나눠 여러 스레드(병렬 스트림)가 나눠 한다. 띠마다 픽셀이 겹치지 않아 잠금이 필요 없다.
 * 결과 이미지와 버퍼는 다음 프레임에 다시 쓴다. 화면 스레드에서만 부른다.
 */
final class TerrainRenderer {

    /** 모형 격자에 쓰는 높이 단계 (1 = 원래 30초 칸의 2배, 약 1.8km). 모형이 크게 흐린 모양이라 이 정도로 충분하다 */
    private static final int MESH_LEVEL = 1;
    private static final int BAND_ROWS = 32;   // 병렬로 나눠 칠할 띠 높이 (픽셀)
    /** 선의 점이 칠한 겉면보다 이만큼(깊이의 비율) 넘게 뒤에 있으면 가려졌다고 본다 */
    private static final double DEPTH_TOLERANCE = 0.003;

    // 모형 격자 (한 번 만들고 바꾸지 않음): 꼭짓점마다 지도 좌표, 높이, 음영
    private final int cols;
    private final int rows;
    private final double[] gx;
    private final double[] gy;
    private final double[] gz;
    private final float[] gs;
    private final Terrain terrain;

    // 프레임마다 다시 쓰는 버퍼
    private BufferedImage frame;
    private double scale = 1;
    private int[] color;
    private float[] depth;
    private float[] shade;
    private float[] vx = new float[0];
    private float[] vy = new float[0];
    private float[] vz = new float[0];
    private boolean[] valid = new boolean[0];

    /**
     * 한반도 전체의 모형 격자를 만든다 (프로그램이 시작할 때 한 번).
     *
     * @param terrain 지형
     */
    TerrainRenderer(Terrain terrain) {
        this.terrain = terrain;
        cols = terrain.cols(MESH_LEVEL);
        rows = terrain.rows(MESH_LEVEL);
        gx = new double[cols];
        gy = new double[rows];
        gz = new double[cols * rows];
        gs = new float[cols * rows];
        for (int c = 0; c < cols; c++) {
            gx[c] = terrain.cellX(c, MESH_LEVEL);
        }
        for (int r = 0; r < rows; r++) {
            gy[r] = terrain.cellY(r, MESH_LEVEL);
            for (int c = 0; c < cols; c++) {
                gz[r * cols + c] = terrain.cellHeight(c, r, MESH_LEVEL);
                gs[r * cols + c] = (float) terrain.cellShade(c, r, MESH_LEVEL);
            }
        }
    }

    /**
     * 화면에 보이는 지도 좌표 범위를 구한다. 화면 네 모서리가 카메라가 바라보는 높이에 닿는 점을 감싼다.
     *
     * @param cam    카메라
     * @param width  화면 너비
     * @param height 화면 높이
     * @return 지도 좌표의 사각형
     */
    static Rectangle2D visibleGround(Camera cam, double width, double height) {
        Rectangle2D box = null;
        for (double[] corner : new double[][] {{0, 0}, {width, 0}, {0, height}, {width, height}}) {
            Point2D p = cam.ground(corner[0], corner[1]);
            if (box == null) {
                box = new Rectangle2D.Double(p.getX(), p.getY(), 0, 0);
            } else {
                box.add(p);
            }
        }
        return box;
    }

    /**
     * 한 프레임의 모형을 칠한다: 격자를 투영하고 픽셀마다 깊이와 음영을 구한다. 지역 그림을 그리기 전에 불러,
     * 지역 경계선이 이 깊이로 산 뒤에 가려진 부분을 알 수 있게 한다 ({@link #visible}).
     *
     * @param cam   카메라 (화면 px 기준)
     * @param w     결과 이미지 너비 (픽셀)
     * @param h     결과 이미지 높이 (픽셀)
     * @param scale 결과 이미지 픽셀 / 화면 px (레티나 2)
     */
    void shade(Camera cam, int w, int h, double scale) {
        ensureFrame(w, h);
        this.scale = scale;
        Arrays.fill(depth, Float.MAX_VALUE);
        Arrays.fill(shade, 1f);
        project(cam, scale);
        rasterize(w, h);
    }

    /**
     * 칠한 모형에 지역 그림을 합쳐 한 프레임을 만든다 ({@link #shade} 다음에 부른다).
     *
     * @param regions 지역 그림 (결과 이미지와 같은 크기, ARGB, 투명한 곳은 바다)
     * @param sea     바다 색 (RGB)
     * @return 결과 이미지 (다음 프레임에 다시 쓰므로 바로 화면에 그린다)
     */
    BufferedImage compose(BufferedImage regions, int sea) {
        int w = frame.getWidth();
        int h = frame.getHeight();
        int[] src = ((DataBufferInt) regions.getRaster().getDataBuffer()).getData();
        IntStream.range(0, h).parallel().forEach(y -> {
            for (int i = y * w, end = i + w; i < end; i++) {
                color[i] = compose(src[i], sea, shade[i]);
            }
        });
        return frame;
    }

    /**
     * 모형 겉면 위의 한 점이 이번 프레임에 보이는지 구한다 (산 뒤에 가려지지 않았는지). 그 픽셀 둘레 3×3 중 하나라도
     * 칠한 깊이가 점의 깊이와 거의 같거나 더 멀면 보인다고 본다 (겉면 위의 점은 픽셀 가운데와 조금 어긋나므로).
     *
     * @param sx    화면 x (화면 px)
     * @param sy    화면 y (화면 px)
     * @param depth 카메라에서의 깊이 ({@link Camera#project}의 세 번째 값)
     * @return 보이면 true
     */
    boolean visible(double sx, double sy, double depth) {
        if (frame == null) {
            return true;
        }
        int w = frame.getWidth();
        int h = frame.getHeight();
        int px = (int) Math.floor(sx * scale);
        int py = (int) Math.floor(sy * scale);
        float limit = (float) (depth * (1 - DEPTH_TOLERANCE));
        for (int y = Math.max(0, py - 1); y <= Math.min(h - 1, py + 1); y++) {
            for (int x = Math.max(0, px - 1); x <= Math.min(w - 1, px + 1); x++) {
                if (this.depth[y * w + x] >= limit) {
                    return true;
                }
            }
        }
        return px < -1 || py < -1 || px > w || py > h;   // 화면 밖은 가릴 것이 없다
    }

    /**
     * 모형 격자 한 칸의 가로 크기 (지도 좌표). 지역 경계를 이보다 잘게 나눠 투영하면 선이 격자 삼각형 겉면을 따라간다.
     *
     * @return 지도 좌표 길이
     */
    double cellSize() {
        return gx.length > 1 ? gx[1] - gx[0] : 1;
    }

    /**
     * 결과 이미지와 버퍼를 크기에 맞게 준비한다 (크기가 같으면 다시 쓴다).
     *
     * @param w 너비
     * @param h 높이
     */
    private void ensureFrame(int w, int h) {
        if (frame == null || frame.getWidth() != w || frame.getHeight() != h) {
            frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            color = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
            depth = new float[w * h];
            shade = new float[w * h];
        }
        if (vx.length != gz.length) {
            vx = new float[gz.length];
            vy = new float[gz.length];
            vz = new float[gz.length];
            valid = new boolean[gz.length];
        }
    }

    /**
     * 모형 격자의 모든 꼭짓점을 화면에 투영한다 (행마다 다른 스레드).
     *
     * @param cam   카메라
     * @param scale 결과 이미지 배율
     */
    private void project(Camera cam, double scale) {
        IntStream.range(0, rows).parallel().forEach(r -> {
            double[] p = new double[3];
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                valid[i] = cam.project(gx[c], gy[r], gz[i], p);
                vx[i] = (float) (p[0] * scale);
                vy[i] = (float) (p[1] * scale);
                vz[i] = (float) p[2];
            }
        });
    }

    /**
     * 격자 칸을 화면 띠별로 나눠 모은 뒤, 띠마다 다른 스레드에서 음영을 칠한다. 화면 밖 칸은 건너뛴다.
     *
     * @param w 이미지 너비
     * @param h 이미지 높이
     */
    private void rasterize(int w, int h) {
        int bands = (h + BAND_ROWS - 1) / BAND_ROWS;
        int quads = (cols - 1) * (rows - 1);
        int[] counts = new int[bands + 1];
        int[] from = new int[quads];
        int[] to = new int[quads];
        for (int q = 0; q < quads; q++) {
            int a = (q / (cols - 1)) * cols + q % (cols - 1);
            int b = a + 1;
            int c = a + cols;
            int d = c + 1;
            from[q] = -1;
            if (!(valid[a] && valid[b] && valid[c] && valid[d])) {
                continue;
            }
            float minX = Math.min(Math.min(vx[a], vx[b]), Math.min(vx[c], vx[d]));
            float maxX = Math.max(Math.max(vx[a], vx[b]), Math.max(vx[c], vx[d]));
            float minY = Math.min(Math.min(vy[a], vy[b]), Math.min(vy[c], vy[d]));
            float maxY = Math.max(Math.max(vy[a], vy[b]), Math.max(vy[c], vy[d]));
            if (maxX < 0 || minX >= w || maxY < 0 || minY >= h) {
                continue;
            }
            from[q] = Math.max(0, (int) minY) / BAND_ROWS;
            to[q] = Math.min(h - 1, (int) maxY) / BAND_ROWS;
            for (int band = from[q]; band <= to[q]; band++) {
                counts[band + 1]++;
            }
        }
        for (int band = 0; band < bands; band++) {
            counts[band + 1] += counts[band];
        }
        int[] list = new int[counts[bands]];
        int[] fill = Arrays.copyOf(counts, bands);
        for (int q = 0; q < quads; q++) {
            if (from[q] >= 0) {
                for (int band = from[q]; band <= to[q]; band++) {
                    list[fill[band]++] = q;
                }
            }
        }
        IntStream.range(0, bands).parallel().forEach(band -> {
            int top = band * BAND_ROWS;
            int bottom = Math.min(h, top + BAND_ROWS);
            for (int i = counts[band]; i < counts[band + 1]; i++) {
                int q = list[i];
                int a = (q / (cols - 1)) * cols + q % (cols - 1);
                triangle(a, a + 1, a + cols + 1, top, bottom, w);
                triangle(a, a + cols + 1, a + cols, top, bottom, w);
            }
        });
    }

    /**
     * 삼각형 하나의 음영을 띠 안에서 칠한다. 픽셀 가운데마다 무게(barycentric)를 구해 깊이·음영을 잇고,
     * 그 픽셀에 이미 칠한 것보다 가까울 때만 칠한다.
     *
     * @param i0     꼭짓점 순번
     * @param i1     꼭짓점 순번
     * @param i2     꼭짓점 순번
     * @param top    띠 위쪽 행 (포함)
     * @param bottom 띠 아래쪽 행 (제외)
     * @param w      이미지 너비
     */
    private void triangle(int i0, int i1, int i2, int top, int bottom, int w) {
        float x0 = vx[i0];
        float y0 = vy[i0];
        float x1 = vx[i1];
        float y1 = vy[i1];
        float x2 = vx[i2];
        float y2 = vy[i2];
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (Math.abs(area) < 1e-6f) {
            return;
        }
        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(top, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(bottom - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        if (minX > maxX || minY > maxY) {
            return;
        }
        float inv = 1 / area;
        // 무게 w0 = 꼭짓점 1→2 변 기준, w1 = 꼭짓점 2→0 변 기준, w2 = 1 − w0 − w1 (x로 1 갈 때 바뀌는 양을 미리 구함)
        float a0 = -(y2 - y1) * inv;
        float a1 = -(y0 - y2) * inv;
        float sx = minX + 0.5f;
        for (int y = minY; y <= maxY; y++) {
            float sy = y + 0.5f;
            float w0 = ((x2 - x1) * (sy - y1) - (y2 - y1) * (sx - x1)) * inv;
            float w1 = ((x0 - x2) * (sy - y2) - (y0 - y2) * (sx - x2)) * inv;
            int row = y * w;
            for (int x = minX; x <= maxX; x++, w0 += a0, w1 += a1) {
                float w2 = 1 - w0 - w1;
                if (w0 < -1e-4f || w1 < -1e-4f || w2 < -1e-4f) {
                    continue;
                }
                float z = w0 * vz[i0] + w1 * vz[i1] + w2 * vz[i2];
                int idx = row + x;
                if (z < depth[idx]) {
                    depth[idx] = z;
                    shade[idx] = w0 * gs[i0] + w1 * gs[i1] + w2 * gs[i2];
                }
            }
        }
    }

    /**
     * 모형 겉면 위 한 점의 높이를 구한다 (격자 삼각형 위에서, 칠할 때와 같은 나눔). 지역 경계·이름, 클릭 판정이 이 높이를 써서
     * 화면에 보이는 면과 어긋나지 않는다. 격자 밖은 0(바다)이다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     * @return 높이 (지도 좌표)
     */
    double surfaceHeight(double x, double y) {
        double fx = terrain.colAt(x, MESH_LEVEL);
        double fy = terrain.rowAt(y, MESH_LEVEL);
        if (fx < 0 || fy < 0 || fx > cols - 1 || fy > rows - 1) {
            return 0;
        }
        int i = Math.min((int) fx, cols - 2);
        int j = Math.min((int) fy, rows - 2);
        double u = fx - i;
        double v = fy - j;
        int a = j * cols + i;
        double h00 = gz[a];
        double h10 = gz[a + 1];
        double h01 = gz[a + cols];
        double h11 = gz[a + cols + 1];
        // rasterize와 같은 나눔: 대각선 (0,0)–(1,1)
        return u >= v ? h00 + (h10 - h00) * u + (h11 - h10) * v : h00 + (h11 - h01) * u + (h01 - h00) * v;
    }

    /**
     * 픽셀 하나를 합친다: 지역 색에만 음영을 곱하고, 바다(지역 그림의 투명한 부분)는 음영 없이 바다 색 그대로 둔다.
     * 그래서 해안 근처 격자의 음영이 바다로 번져 톱니처럼 보이지 않는다 (D-037). 해안선의 부드러운 가장자리는 투명도만큼 섞는다.
     *
     * @param argb 지역 그림 픽셀
     * @param sea  바다 색
     * @param s    음영
     * @return RGB
     */
    private static int compose(int argb, int sea, float s) {
        int a = argb >>> 24;
        if (a == 0) {
            return sea;
        }
        int land = shadeRgb(argb, s);
        if (a == 255) {
            return land;
        }
        int r = (((land >> 16) & 0xff) * a + ((sea >> 16) & 0xff) * (255 - a)) / 255;
        int g = (((land >> 8) & 0xff) * a + ((sea >> 8) & 0xff) * (255 - a)) / 255;
        int b = ((land & 0xff) * a + (sea & 0xff) * (255 - a)) / 255;
        return r << 16 | g << 8 | b;
    }

    /**
     * 색에 음영을 곱한다.
     *
     * @param rgb 색
     * @param s   음영
     * @return 음영을 곱한 RGB
     */
    private static int shadeRgb(int rgb, float s) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xff) * s));
        int g = Math.min(255, (int) (((rgb >> 8) & 0xff) * s));
        int b = Math.min(255, (int) ((rgb & 0xff) * s));
        return r << 16 | g << 8 | b;
    }
}
