package com.newsbando.map;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * 고정된 한반도 모형을 카메라로 보는 순수 Java 렌더러 (D-028: 라이브러리 없음, z-버퍼 / D-034: 덩어리 하나, 매끈한 겉면).
 * <ol>
 *   <li>보이는 곳에 촘촘한 격자를 깔고 꼭짓점을 모형 높이({@link Terrain})로 올린다. 바다는 높이 0의 겉면이고, 육지는 해안에서
 *       둥글게 솟는다. 높이·음영은 두 높이 단계를 섞어 구해 확대·축소해도 모양이 튀지 않고, 음영은 꼭짓점 사이를 부드럽게 이어
 *       칠해 삼각형이 보이지 않는다</li>
 *   <li>색은 지역 그림(드레이프)에서 가져온다. 드레이프에서 투명한 곳은 바다 색으로 칠한다</li>
 *   <li>삼각형을 화면 가로 띠별로 나눠 여러 스레드(병렬 스트림)가 깊이를 비교하며(z-버퍼) 칠한다. 띠마다 픽셀이 겹치지 않아 잠금이 필요 없다</li>
 * </ol>
 * 모형은 지도 좌표에 고정되어 있어, 확대·기울이기는 같은 모형을 다른 거리·각도에서 보는 것뿐이다.
 * 결과 이미지와 버퍼는 다음 프레임에 다시 쓴다. 화면 스레드에서만 부른다.
 */
final class TerrainRenderer {

    private static final int MAX_VERTICES = 250_000;    // 윗면 격자 꼭짓점 상한 (넘으면 간격을 넓힌다)
    private static final int BAND_ROWS = 32;            // 병렬로 나눠 칠할 띠 높이 (픽셀)

    /**
     * 모형에 입히는 지역 그림 (2D 지도 그림을 지도 좌표 사각형에 그린 것). 투명한 픽셀은 바다다.
     *
     * @param pixels ARGB 픽셀
     * @param width  너비
     * @param height 높이
     * @param x0     왼쪽 위 지도 좌표 x
     * @param y0     왼쪽 위 지도 좌표 y
     * @param scale  지도 좌표 1당 픽셀 수
     */
    record Drape(int[] pixels, int width, int height, double x0, double y0, double scale) {

        /**
         * 그림이 덮는 지도 좌표 범위.
         *
         * @return 사각형
         */
        Rectangle2D bounds() {
            return new Rectangle2D.Double(x0, y0, width / scale, height / scale);
        }
    }

    private BufferedImage frame;
    private int[] color;
    private float[] depth;

    // 삼각형 목록: 꼭짓점 3개씩 화면 x·y, 깊이, 그림 좌표, 음영
    private int count;
    private float[] px = new float[0];
    private float[] py = new float[0];
    private float[] pz = new float[0];
    private float[] pu = new float[0];
    private float[] pv = new float[0];
    private float[] ps = new float[0];

    // 이번 프레임 격자 (이름·경계, 클릭 판정의 높이를 보이는 면과 똑같이 맞추는 데 쓴다)
    private double gridX0;
    private double gridY0;
    private double gridStep;
    private int gridNx;
    private int gridNy;
    private double[] gridHeight = new double[0];
    private double fallbackHeight;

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
     * 한 프레임을 그린다.
     *
     * @param cam     카메라 (화면 px 기준)
     * @param terrain 지형
     * @param drape   지역 그림
     * @param width   화면 너비 (px)
     * @param height  화면 높이 (px)
     * @param scale   결과 이미지 픽셀 / 화면 px (레티나에서 멈춰 있으면 2, 움직이는 동안 1)
     * @param meshPx  격자 한 칸의 화면 크기 (px, 화면 가운데 기준)
     * @param sea     바다 색 (RGB)
     * @return 결과 이미지 (다음 프레임에 다시 쓰므로 바로 화면에 그린다)
     */
    BufferedImage render(Camera cam, Terrain terrain, Drape drape, int width, int height,
                         double scale, double meshPx, int sea) {
        int w = Math.max(1, (int) Math.ceil(width * scale));
        int h = Math.max(1, (int) Math.ceil(height * scale));
        ensureFrame(w, h);
        Arrays.fill(color, sea);
        Arrays.fill(depth, Float.MAX_VALUE);
        count = 0;
        fallbackHeight = terrain.thickness();

        // 화면 아래 바깥의 산은 위로 솟아, 위 바깥의 낮은 해안·바다는 아래로 내려가 화면 안에 보일 수 있어 범위를 넓힌다
        Rectangle2D ground = visibleGround(cam, width, height);
        double spare = Math.max(ground.getWidth(), ground.getHeight()) * 0.02 + meshPx * 2 / cam.scale();
        double tall = Math.max(terrain.maxHeight() - cam.pivot(), cam.pivot());   // 기준 높이에서 가장 먼 위·아래 높이
        addSurface(cam, terrain, drape, grow(ground, tall * 1.5 + spare), meshPx, scale);
        rasterize(w, h, drape, sea);
        return frame;
    }

    /**
     * 사각형을 사방으로 넓힌다.
     *
     * @param r      사각형
     * @param margin 넓힐 폭
     * @return 새 사각형
     */
    private static Rectangle2D grow(Rectangle2D r, double margin) {
        return new Rectangle2D.Double(r.getX() - margin, r.getY() - margin,
                r.getWidth() + margin * 2, r.getHeight() + margin * 2);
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
        }
    }

    /**
     * 모형 겉면의 삼각형을 더한다. 높이·음영은 격자 간격에 맞는 두 높이 단계를 섞어 구한다.
     *
     * @param cam     카메라
     * @param terrain 지형
     * @param drape   지역 그림
     * @param area    덮을 지도 좌표 범위
     * @param meshPx  격자 한 칸의 화면 크기 (px)
     * @param scale   결과 이미지 배율
     */
    private void addSurface(Camera cam, Terrain terrain, Drape drape, Rectangle2D area, double meshPx, double scale) {
        double step = meshPx / cam.scale();
        double vertices = (area.getWidth() / step + 2) * (area.getHeight() / step + 2);
        if (vertices > MAX_VERTICES) {
            step *= Math.sqrt(vertices / MAX_VERTICES);
        }
        double x0 = Math.floor(area.getMinX() / step) * step;
        double y0 = Math.floor(area.getMinY() / step) * step;
        int nx = (int) Math.ceil((area.getMaxX() - x0) / step) + 1;
        int ny = (int) Math.ceil((area.getMaxY() - y0) / step) + 1;
        double levelF = terrain.levelFor(step);
        int lo = (int) Math.floor(levelF);
        int hi = Math.min(terrain.levelCount() - 1, lo + 1);
        double mix = levelF - lo;

        double[] colLo = new double[nx];
        double[] colHi = new double[nx];
        for (int i = 0; i < nx; i++) {
            colLo[i] = terrain.colAt(x0 + i * step, lo);
            colHi[i] = terrain.colAt(x0 + i * step, hi);
        }
        int n = nx * ny;
        double[] sx = new double[n];
        double[] sy = new double[n];
        double[] sz = new double[n];
        double[] hz = new double[n];
        double[] sh = new double[n];
        boolean[] ok = new boolean[n];
        double[] p = new double[3];
        for (int j = 0; j < ny; j++) {
            double y = y0 + j * step;
            double rowLo = terrain.rowAt(y, lo);
            double rowHi = terrain.rowAt(y, hi);
            for (int i = 0; i < nx; i++) {
                int idx = j * nx + i;
                double x = x0 + i * step;
                hz[idx] = terrain.heightAt(colLo[i], rowLo, lo) * (1 - mix) + terrain.heightAt(colHi[i], rowHi, hi) * mix;
                sh[idx] = terrain.shadeAt(colLo[i], rowLo, lo) * (1 - mix) + terrain.shadeAt(colHi[i], rowHi, hi) * mix;
                ok[idx] = cam.project(x, y, hz[idx], p);
                sx[idx] = p[0] * scale;
                sy[idx] = p[1] * scale;
                sz[idx] = p[2];
            }
        }
        gridX0 = x0;
        gridY0 = y0;
        gridStep = step;
        gridNx = nx;
        gridNy = ny;
        gridHeight = hz;

        for (int j = 0; j < ny - 1; j++) {
            for (int i = 0; i < nx - 1; i++) {
                int a = j * nx + i;
                int[] t = {a, a + 1, a + nx + 1, a, a + nx + 1, a + nx};
                for (int s = 0; s < 6; s += 3) {
                    if (!(ok[t[s]] && ok[t[s + 1]] && ok[t[s + 2]])) {
                        continue;
                    }
                    int v = addTriangle();
                    for (int c = 0; c < 3; c++) {
                        int id = t[s + c];
                        double wx = x0 + (id % nx) * step;
                        double wy = y0 + (id / nx) * step;
                        setVertex(v + c, sx[id], sy[id], sz[id],
                                (wx - drape.x0()) * drape.scale(), (wy - drape.y0()) * drape.scale(), sh[id]);
                    }
                }
            }
        }
    }

    /**
     * 마지막으로 그린 격자의 삼각형 면 위에서 한 점의 높이를 구한다. 지역 경계·이름, 클릭 판정이 모두 이 높이를 써서
     * 화면에 보이는 면과 어긋나지 않는다 (원근에서는 높이가 다르면 화면 자리도 달라진다). 아직 그린 적이 없으면 내륙 바탕 높이다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     * @return 높이 (지도 좌표)
     */
    double surfaceHeight(double x, double y) {
        if (gridNx < 2 || gridNy < 2) {
            return fallbackHeight;
        }
        double fx = Math.max(0, Math.min(gridNx - 1.000001, (x - gridX0) / gridStep));
        double fy = Math.max(0, Math.min(gridNy - 1.000001, (y - gridY0) / gridStep));
        int i = (int) fx;
        int j = (int) fy;
        double u = fx - i;
        double v = fy - j;
        int a = j * gridNx + i;
        double h00 = gridHeight[a];
        double h10 = gridHeight[a + 1];
        double h01 = gridHeight[a + gridNx];
        double h11 = gridHeight[a + gridNx + 1];
        // addSurface와 같은 나눔: 대각선 (0,0)–(1,1)
        return u >= v ? h00 + (h10 - h00) * u + (h11 - h10) * v : h00 + (h11 - h01) * u + (h01 - h00) * v;
    }

    /**
     * 삼각형 하나의 자리를 만든다 (배열이 모자라면 두 배로 늘린다).
     *
     * @return 첫 꼭짓점 순번
     */
    private int addTriangle() {
        if (3 * count == px.length) {
            int size = Math.max(1024, count * 2);
            px = Arrays.copyOf(px, size * 3);
            py = Arrays.copyOf(py, size * 3);
            pz = Arrays.copyOf(pz, size * 3);
            pu = Arrays.copyOf(pu, size * 3);
            pv = Arrays.copyOf(pv, size * 3);
            ps = Arrays.copyOf(ps, size * 3);
        }
        return 3 * count++;
    }

    /**
     * 꼭짓점 하나의 값을 넣는다.
     *
     * @param i 꼭짓점 순번
     * @param x 화면 x (결과 이미지 픽셀)
     * @param y 화면 y
     * @param z 카메라에서의 깊이
     * @param u 드레이프 x
     * @param v 드레이프 y
     * @param s 음영
     */
    private void setVertex(int i, double x, double y, double z, double u, double v, double s) {
        px[i] = (float) x;
        py[i] = (float) y;
        pz[i] = (float) z;
        pu[i] = (float) u;
        pv[i] = (float) v;
        ps[i] = (float) s;
    }

    /**
     * 삼각형을 화면 띠별로 나눠 모은 뒤, 띠마다 다른 스레드에서 칠한다.
     *
     * @param w     이미지 너비
     * @param h     이미지 높이
     * @param drape 지역 그림
     * @param sea   바다 색
     */
    private void rasterize(int w, int h, Drape drape, int sea) {
        int bands = (h + BAND_ROWS - 1) / BAND_ROWS;
        int[] counts = new int[bands + 1];
        int[] from = new int[count];
        int[] to = new int[count];
        for (int t = 0; t < count; t++) {
            int v = 3 * t;
            float minX = Math.min(px[v], Math.min(px[v + 1], px[v + 2]));
            float maxX = Math.max(px[v], Math.max(px[v + 1], px[v + 2]));
            float minY = Math.min(py[v], Math.min(py[v + 1], py[v + 2]));
            float maxY = Math.max(py[v], Math.max(py[v + 1], py[v + 2]));
            from[t] = -1;
            if (maxX < 0 || minX >= w || maxY < 0 || minY >= h) {
                continue;
            }
            from[t] = Math.max(0, (int) minY) / BAND_ROWS;
            to[t] = Math.min(h - 1, (int) maxY) / BAND_ROWS;
            for (int b = from[t]; b <= to[t]; b++) {
                counts[b + 1]++;
            }
        }
        for (int b = 0; b < bands; b++) {
            counts[b + 1] += counts[b];
        }
        int[] list = new int[counts[bands]];
        int[] fill = Arrays.copyOf(counts, bands);
        for (int t = 0; t < count; t++) {
            if (from[t] >= 0) {
                for (int b = from[t]; b <= to[t]; b++) {
                    list[fill[b]++] = t;
                }
            }
        }
        IntStream.range(0, bands).parallel().forEach(b -> {
            int top = b * BAND_ROWS;
            int bottom = Math.min(h, top + BAND_ROWS);
            for (int i = counts[b]; i < counts[b + 1]; i++) {
                triangle(list[i], top, bottom, w, drape, sea);
            }
        });
    }

    /**
     * 삼각형 하나를 띠 안에서 칠한다. 픽셀 가운데마다 무게(barycentric)를 구해 깊이·그림 좌표·음영을 잇고,
     * 그 픽셀에 이미 그린 것보다 가까울 때만 칠한다 (음영은 꼭짓점 사이를 부드럽게 잇는다).
     *
     * @param t      삼각형 순번
     * @param top    띠 위쪽 행 (포함)
     * @param bottom 띠 아래쪽 행 (제외)
     * @param w      이미지 너비
     * @param drape  지역 그림
     * @param sea    바다 색 (드레이프의 투명한 곳)
     */
    private void triangle(int t, int top, int bottom, int w, Drape drape, int sea) {
        int i0 = 3 * t;
        int i1 = i0 + 1;
        int i2 = i0 + 2;
        float x0 = px[i0];
        float y0 = py[i0];
        float x1 = px[i1];
        float y1 = py[i1];
        float x2 = px[i2];
        float y2 = py[i2];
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
        int[] tex = drape.pixels();
        int tw = drape.width();
        int th = drape.height();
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
                float z = w0 * pz[i0] + w1 * pz[i1] + w2 * pz[i2];
                int idx = row + x;
                if (z >= depth[idx]) {
                    continue;
                }
                int u = (int) (w0 * pu[i0] + w1 * pu[i1] + w2 * pu[i2]);
                int v = (int) (w0 * pv[i0] + w1 * pv[i1] + w2 * pv[i2]);
                int rgb = tex[Math.max(0, Math.min(th - 1, v)) * tw + Math.max(0, Math.min(tw - 1, u))];
                if ((rgb >>> 24) < 128) {
                    rgb = sea;   // 지역 밖은 바다
                }
                depth[idx] = z;
                color[idx] = shadeRgb(rgb, w0 * ps[i0] + w1 * ps[i1] + w2 * ps[i2]);
            }
        }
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
