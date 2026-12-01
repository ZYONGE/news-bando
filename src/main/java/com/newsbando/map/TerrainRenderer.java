package com.newsbando.map;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * 한반도 판을 3D로 그리는 순수 Java 렌더러 (D-028: 라이브러리 없음, z-버퍼 / D-032: 로우 폴리, 두꺼운 판, 둥근 모서리).
 * <ol>
 *   <li><b>윗면</b>: 보이는 땅에 화면 기준 일정한 크기의 삼각형 격자를 깔고, 꼭짓점 높이 = 판 두께 + 기복으로 올린다.
 *       삼각형마다 기울기로 음영 하나를 정해 각진 면(로우 폴리)으로 칠하고, 색은 지역 그림(드레이프)에서 가져온다.
 *       드레이프에서 투명한 곳(바다, 해안선 둘레의 둥근 모서리 자리)은 칠하지 않는다</li>
 *   <li><b>옆면</b>: 해안선 선분마다 바다(높이 0)에서 판 위까지 벽을 세우고, 위쪽 모서리는 몇 단의 띠로 안쪽을 향해 둥글게 깎는다</li>
 *   <li>모든 삼각형을 화면 가로 띠별로 나눠 여러 스레드(병렬 스트림)가 깊이를 비교하며(z-버퍼) 칠한다. 띠마다 픽셀이 겹치지 않아 잠금이 필요 없다</li>
 * </ol>
 * 높이·두께·면 크기·모서리 반지름이 모두 화면 px라 확대·축소해도 모양이 같다. 결과 이미지와 버퍼는 다음 프레임에 다시 쓴다.
 * 화면 스레드에서만 부른다.
 */
final class TerrainRenderer {

    /** 빛 방향 (북서쪽 위 45°): x 동쪽, y 남쪽, z 위 */
    private static final double LIGHT_X = -0.5;
    private static final double LIGHT_Y = -0.5;
    private static final double LIGHT_Z = Math.sqrt(0.5);
    private static final double SHADE_STRENGTH = 0.9;   // 면 음영 세기
    private static final double SHADE_MIN = 0.55;
    private static final double SHADE_MAX = 1.25;
    private static final int EDGE_STEPS = 4;            // 둥근 모서리를 나누는 띠 수
    private static final int MAX_VERTICES = 250_000;    // 윗면 격자 꼭짓점 상한 (넘으면 간격을 넓힌다)
    private static final int BAND_ROWS = 32;            // 병렬로 나눠 칠할 띠 높이 (픽셀)
    private static final int TEXTURED = -1;             // 삼각형 색: 드레이프에서 가져옴

    /**
     * 판 윗면에 입히는 지역 그림 (2D 지도 그림을 지도 좌표 사각형에 그린 것). 투명한 픽셀은 윗면이 아니다.
     *
     * @param pixels     ARGB 픽셀
     * @param width      너비
     * @param height     높이
     * @param x0         왼쪽 위 지도 좌표 x
     * @param y0         왼쪽 위 지도 좌표 y
     * @param scale      지도 좌표 1당 픽셀 수
     * @param worldPerPx 그렸을 때 화면 1px의 지도 좌표 길이 (둥근 모서리 자리를 비운 폭을 옆면과 맞추는 데 쓴다)
     */
    record Drape(int[] pixels, int width, int height, double x0, double y0, double scale, double worldPerPx) {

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

    // 삼각형 목록: 꼭짓점 3개씩 화면 x·y, 깊이, 그림 좌표 / 삼각형마다 음영과 색(TEXTURED면 드레이프)
    private int count;
    private float[] px = new float[0];
    private float[] py = new float[0];
    private float[] pz = new float[0];
    private float[] pu = new float[0];
    private float[] pv = new float[0];
    private float[] shade = new float[0];
    private int[] solid = new int[0];

    // 이번 프레임 윗면 격자 (옆면 꼭대기 높이를 윗면 면과 똑같이 맞추는 데 쓴다)
    private double gridX0;
    private double gridY0;
    private double gridStep;
    private int gridNx;
    private int gridNy;
    private double[] gridHeight = new double[0];

    /**
     * 화면에 보이는 바다 높이(0)의 지도 좌표 범위를 구한다. 화면 네 모서리가 바다 높이에 닿는 점을 감싼다.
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
     * @param coast   지금 단계의 해안선
     * @param drape   지역 그림
     * @param width   화면 너비 (px)
     * @param height  화면 높이 (px)
     * @param scale   결과 이미지 픽셀 / 화면 px (레티나에서 멈춰 있으면 2, 움직이는 동안 1)
     * @param facetPx 윗면 삼각형 한 변의 화면 크기 (px)
     * @param sea     바다 색 (RGB)
     * @param wall    옆면 색 (RGB)
     * @return 결과 이미지 (다음 프레임에 다시 쓰므로 바로 화면에 그린다)
     */
    BufferedImage render(Camera cam, Terrain terrain, Coastline coast, Drape drape, int width, int height,
                         double scale, double facetPx, int sea, int wall) {
        int w = Math.max(1, (int) Math.ceil(width * scale));
        int h = Math.max(1, (int) Math.ceil(height * scale));
        ensureFrame(w, h);
        Arrays.fill(color, sea);
        Arrays.fill(depth, Float.MAX_VALUE);
        count = 0;

        // 화면 아래 바깥의 판·산이 위로 솟아 화면 안에 보일 수 있어 범위를 넓힌다
        Rectangle2D ground = visibleGround(cam, width, height);
        double margin = (terrain.maxHeight() * 2 + facetPx * 2) / cam.scale()
                + Math.max(ground.getWidth(), ground.getHeight()) * 0.02;
        Rectangle2D area = new Rectangle2D.Double(ground.getX() - margin, ground.getY() - margin,
                ground.getWidth() + margin * 2, ground.getHeight() + margin * 2);

        addTop(cam, terrain, drape, area, facetPx, scale);
        addWalls(cam, coast, drape, area, scale, wall);
        rasterize(w, h, drape);
        return frame;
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
     * 판 윗면의 삼각형을 더한다. 격자는 지도 좌표에 맞춰 깔아 끌어 옮겨도 면이 그대로이고, 칸마다 대각선 방향을 번갈아 각진 느낌을 살린다.
     *
     * @param cam     카메라
     * @param terrain 지형
     * @param drape   지역 그림
     * @param area    덮을 지도 좌표 범위
     * @param facetPx 삼각형 한 변의 화면 크기 (px)
     * @param scale   결과 이미지 배율
     */
    private void addTop(Camera cam, Terrain terrain, Drape drape, Rectangle2D area, double facetPx, double scale) {
        double step = facetPx / cam.scale();
        double vertices = (area.getWidth() / step + 2) * (area.getHeight() / step + 2);
        if (vertices > MAX_VERTICES) {
            step *= Math.sqrt(vertices / MAX_VERTICES);
        }
        double x0 = Math.floor(area.getMinX() / step) * step;
        double y0 = Math.floor(area.getMinY() / step) * step;
        int nx = (int) Math.ceil((area.getMaxX() - x0) / step) + 1;
        int ny = (int) Math.ceil((area.getMaxY() - y0) / step) + 1;
        int level = terrain.levelFor(step);
        double k = cam.scale();

        double[] cols = new double[nx];
        for (int i = 0; i < nx; i++) {
            cols[i] = terrain.colAt(x0 + i * step, level);
        }
        int n = nx * ny;
        double[] sx = new double[n];
        double[] sy = new double[n];
        double[] sz = new double[n];
        double[] hz = new double[n];
        gridX0 = x0;
        gridY0 = y0;
        gridStep = step;
        gridNx = nx;
        gridNy = ny;
        gridHeight = hz;
        boolean[] ok = new boolean[n];
        double[] p = new double[3];
        for (int j = 0; j < ny; j++) {
            double y = y0 + j * step;
            double row = terrain.rowAt(y, level);
            for (int i = 0; i < nx; i++) {
                int idx = j * nx + i;
                double x = x0 + i * step;
                hz[idx] = Terrain.THICKNESS_PX + terrain.reliefAt(cols[i], row, level);
                ok[idx] = cam.project(x, y, hz[idx], p);
                sx[idx] = p[0] * scale;
                sy[idx] = p[1] * scale;
                sz[idx] = p[2];
            }
        }
        for (int j = 0; j < ny - 1; j++) {
            for (int i = 0; i < nx - 1; i++) {
                int a = j * nx + i;
                int[] t = (i + j) % 2 == 0
                        ? new int[] {a, a + 1, a + nx + 1, a, a + nx + 1, a + nx}
                        : new int[] {a, a + 1, a + nx, a + 1, a + nx + 1, a + nx};
                for (int s = 0; s < 6; s += 3) {
                    int i0 = t[s];
                    int i1 = t[s + 1];
                    int i2 = t[s + 2];
                    if (!(ok[i0] && ok[i1] && ok[i2])) {
                        continue;
                    }
                    // 면 기울기는 화면 px 공간(가로 k × 지도 좌표, 세로 px 높이)에서 구해 확대해도 음영이 같다
                    double[] q0 = {k * (x0 + (i0 % nx) * step), k * (y0 + (i0 / nx) * step), hz[i0]};
                    double[] q1 = {k * (x0 + (i1 % nx) * step), k * (y0 + (i1 / nx) * step), hz[i1]};
                    double[] q2 = {k * (x0 + (i2 % nx) * step), k * (y0 + (i2 / nx) * step), hz[i2]};
                    double s0 = faceShade(q0, q1, q2);
                    int base = addTriangle(s0, TEXTURED);
                    int[] ids = {i0, i1, i2};
                    for (int v = 0; v < 3; v++) {
                        int id = ids[v];
                        double wx = x0 + (id % nx) * step;
                        double wy = y0 + (id / nx) * step;
                        setVertex(base + v, sx[id], sy[id], sz[id],
                                (wx - drape.x0()) * drape.scale(), (wy - drape.y0()) * drape.scale());
                    }
                }
            }
        }
    }

    /**
     * 해안선을 따라 판 옆면과 둥근 모서리 띠를 더한다. 단면은 바다(0) → 벽 꼭대기(두께 − 반지름) → 사분원으로 안쪽 반지름만큼 들어가
     * 판 윗면 높이에 닿는다. 옆면 음영은 바깥 방향과 빛으로 정한다.
     *
     * @param cam     카메라
     * @param coast   해안선
     * @param drape   지역 그림 (둥근 모서리 폭을 드레이프와 맞춘다)
     * @param area    덮을 지도 좌표 범위
     * @param scale   결과 이미지 배율
     * @param wall    옆면 색
     */
    private void addWalls(Camera cam, Coastline coast, Drape drape, Rectangle2D area, double scale, int wall) {
        double r = Terrain.EDGE_RADIUS_PX;
        int steps = EDGE_STEPS + 2;
        double[] inset = new double[steps];     // 안쪽으로 들어간 거리 (화면 px)
        double[] lift = new double[steps];      // 판 높이 중 몇 % 높이인지 (0~1)
        double[] normalUp = new double[steps];  // 띠 i → i+1 면이 위를 향한 정도 (sin)
        lift[1] = (Terrain.THICKNESS_PX - r) / Terrain.THICKNESS_PX;
        for (int i = 2; i < steps; i++) {
            double angle = Math.PI / 2 * (i - 1) / EDGE_STEPS;
            inset[i] = r * (1 - Math.cos(angle));
            lift[i] = (Terrain.THICKNESS_PX - r + r * Math.sin(angle)) / Terrain.THICKNESS_PX;
        }
        for (int i = 1; i < steps - 1; i++) {
            normalUp[i] = Math.sin(Math.PI / 2 * (i - 0.5) / EDGE_STEPS);
        }
        double[] pa = new double[3 * steps];
        double[] pb = new double[3 * steps];
        boolean[] oka = new boolean[steps];
        boolean[] okb = new boolean[steps];
        double[] p = new double[3];
        for (int s = 0; s < coast.size(); s++) {
            double ax = coast.x0[s];
            double ay = coast.y0[s];
            double bx = coast.x1[s];
            double by = coast.y1[s];
            if (Math.max(ax, bx) < area.getMinX() || Math.min(ax, bx) > area.getMaxX()
                    || Math.max(ay, by) < area.getMinY() || Math.min(ay, by) > area.getMaxY()) {
                continue;
            }
            for (int i = 0; i < steps; i++) {
                double da = inset[i] * drape.worldPerPx();
                double qax = ax - coast.nx0[s] * da;
                double qay = ay - coast.ny0[s] * da;
                double qbx = bx - coast.nx1[s] * da;
                double qby = by - coast.ny1[s] * da;
                oka[i] = cam.project(qax, qay, surfaceHeight(qax, qay) * lift[i], p);
                pa[3 * i] = p[0] * scale;
                pa[3 * i + 1] = p[1] * scale;
                pa[3 * i + 2] = p[2];
                okb[i] = cam.project(qbx, qby, surfaceHeight(qbx, qby) * lift[i], p);
                pb[3 * i] = p[0] * scale;
                pb[3 * i + 1] = p[1] * scale;
                pb[3 * i + 2] = p[2];
            }
            double mx = coast.nx0[s] + coast.nx1[s];
            double my = coast.ny0[s] + coast.ny1[s];
            double len = Math.hypot(mx, my);
            mx = len > 0 ? mx / len : 0;
            my = len > 0 ? my / len : 0;
            for (int i = 0; i < steps - 1; i++) {
                if (!(oka[i] && okb[i] && oka[i + 1] && okb[i + 1])) {
                    continue;
                }
                double up = normalUp[i];
                double side = Math.sqrt(1 - up * up);
                double dot = mx * side * LIGHT_X + my * side * LIGHT_Y + up * LIGHT_Z;
                double sh = clampShade(1 + SHADE_STRENGTH * (dot - LIGHT_Z));
                int t = addTriangle(sh, wall);
                setVertex(t, pa[3 * i], pa[3 * i + 1], pa[3 * i + 2], 0, 0);
                setVertex(t + 1, pb[3 * i], pb[3 * i + 1], pb[3 * i + 2], 0, 0);
                setVertex(t + 2, pb[3 * i + 3], pb[3 * i + 4], pb[3 * i + 5], 0, 0);
                t = addTriangle(sh, wall);
                setVertex(t, pa[3 * i], pa[3 * i + 1], pa[3 * i + 2], 0, 0);
                setVertex(t + 1, pb[3 * i + 3], pb[3 * i + 4], pb[3 * i + 5], 0, 0);
                setVertex(t + 2, pa[3 * i + 3], pa[3 * i + 4], pa[3 * i + 5], 0, 0);
            }
        }
    }

    /**
     * 마지막으로 그린 윗면 격자의 삼각형 면 위에서 한 점의 높이를 구한다. 옆면 꼭대기, 지역 경계·이름, 클릭 판정이 모두 이 높이를 써서
     * 화면에 보이는 면과 어긋나지 않는다 (원근에서는 높이가 다르면 화면 자리도 달라진다). 아직 그린 적이 없으면 판 두께다.
     *
     * @param x 지도 좌표 x
     * @param y 지도 좌표 y
     * @return 높이 (화면 px)
     */
    double surfaceHeight(double x, double y) {
        if (gridNx < 2 || gridNy < 2) {
            return Terrain.THICKNESS_PX;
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
        if ((i + j) % 2 == 0) {   // 대각선 (0,0)–(1,1): addTop과 같은 나눔
            return u >= v ? h00 + (h10 - h00) * u + (h11 - h10) * v : h00 + (h11 - h01) * u + (h01 - h00) * v;
        }
        // 대각선 (1,0)–(0,1)
        return u + v <= 1 ? h00 + (h10 - h00) * u + (h01 - h00) * v
                : h11 + (h01 - h11) * (1 - u) + (h10 - h11) * (1 - v);
    }

    /**
     * 삼각형 면의 음영을 구한다 (평평하면 1, 북서쪽을 향하면 밝고 남동쪽이면 어둡다).
     *
     * @param a 꼭짓점 (화면 px 공간)
     * @param b 꼭짓점
     * @param c 꼭짓점
     * @return 색에 곱할 값
     */
    private static double faceShade(double[] a, double[] b, double[] c) {
        double ux = b[0] - a[0];
        double uy = b[1] - a[1];
        double uz = b[2] - a[2];
        double vx = c[0] - a[0];
        double vy = c[1] - a[1];
        double vz = c[2] - a[2];
        double nx = uy * vz - uz * vy;
        double ny = uz * vx - ux * vz;
        double nz = ux * vy - uy * vx;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len == 0) {
            return 1;
        }
        if (nz < 0) {
            len = -len;   // 위를 향하게
        }
        double dot = (nx * LIGHT_X + ny * LIGHT_Y + nz * LIGHT_Z) / len;
        return clampShade(1 + SHADE_STRENGTH * (dot - LIGHT_Z));
    }

    /**
     * 음영 값을 정한 범위로 자른다.
     *
     * @param s 음영
     * @return 잘린 음영
     */
    private static double clampShade(double s) {
        return Math.max(SHADE_MIN, Math.min(SHADE_MAX, s));
    }

    /**
     * 삼각형 하나의 자리를 만든다 (배열이 모자라면 두 배로 늘린다).
     *
     * @param s   음영
     * @param rgb 색, {@link #TEXTURED}면 드레이프에서 가져옴
     * @return 첫 꼭짓점 순번
     */
    private int addTriangle(double s, int rgb) {
        if (count == shade.length) {
            int size = Math.max(1024, count * 2);
            px = Arrays.copyOf(px, size * 3);
            py = Arrays.copyOf(py, size * 3);
            pz = Arrays.copyOf(pz, size * 3);
            pu = Arrays.copyOf(pu, size * 3);
            pv = Arrays.copyOf(pv, size * 3);
            shade = Arrays.copyOf(shade, size);
            solid = Arrays.copyOf(solid, size);
        }
        shade[count] = (float) s;
        solid[count] = rgb;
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
     */
    private void setVertex(int i, double x, double y, double z, double u, double v) {
        px[i] = (float) x;
        py[i] = (float) y;
        pz[i] = (float) z;
        pu[i] = (float) u;
        pv[i] = (float) v;
    }

    /**
     * 삼각형을 화면 띠별로 나눠 모은 뒤, 띠마다 다른 스레드에서 칠한다.
     *
     * @param w     이미지 너비
     * @param h     이미지 높이
     * @param drape 지역 그림
     */
    private void rasterize(int w, int h, Drape drape) {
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
                triangle(list[i], top, bottom, w, drape);
            }
        });
    }

    /**
     * 삼각형 하나를 띠 안에서 칠한다. 픽셀 가운데마다 무게(barycentric)를 구해 깊이·그림 좌표를 잇고,
     * 그 픽셀에 이미 그린 것보다 가까울 때만 칠한다. 음영은 삼각형 하나에 하나(각진 면)다.
     *
     * @param t      삼각형 순번
     * @param top    띠 위쪽 행 (포함)
     * @param bottom 띠 아래쪽 행 (제외)
     * @param w      이미지 너비
     * @param drape  지역 그림
     */
    private void triangle(int t, int top, int bottom, int w, Drape drape) {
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
        float s = shade[t];
        int fixed = solid[t];
        int fixedShaded = fixed == TEXTURED ? 0 : shadeRgb(fixed, s);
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
                int rgb = fixedShaded;
                if (fixed == TEXTURED) {
                    int u = (int) (w0 * pu[i0] + w1 * pu[i1] + w2 * pu[i2]);
                    int v = (int) (w0 * pv[i0] + w1 * pv[i1] + w2 * pv[i2]);
                    int argb = tex[Math.max(0, Math.min(th - 1, v)) * tw + Math.max(0, Math.min(tw - 1, u))];
                    if ((argb >>> 24) < 128) {
                        continue;   // 바다·둥근 모서리 자리: 윗면이 아니다
                    }
                    rgb = shadeRgb(argb, s);
                }
                depth[idx] = z;
                color[idx] = rgb;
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
