import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 개발 도구: NOAA ETOPO 2022 15초 고도 타일에서 한반도 범위만 잘라 3D 지도용 고도 파일(terrain.bin)을 만든다 (D-030).
 * <ol>
 *   <li>북위 33.0~43.2°, 동경 124.0~132.0° 범위만 읽는다 (독도 131.86°까지 들어가게, D-034)</li>
 *   <li>15초 칸 2×2개를 평균해 30초(약 900m) 간격으로 줄인다</li>
 *   <li>바다(0m 미만)는 0으로 한다. 지도 밖 육지(중국·일본 등)는 프로그램이 지도 경계로 지운다</li>
 *   <li>3×3 평균을 SMOOTH_PASSES번 되풀이해 둥글게 다듬는다 (경계를 둥글게 다듬는 지도 스타일에 맞춤)</li>
 * </ol>
 * 원본 GeoTIFF는 256×256 타일, deflate 압축, 부동소수 예측(Predictor 3)이다. JDK의 TIFF 읽기는 부동소수 예측을
 * 지원하지 않아, 이 형식만 직접 푼다 (라이브러리 없음, {@link Inflater} 사용).
 * <p>
 * 실행: {@code java tools/map/TerrainBuilder.java} (저장소 맨 위 폴더에서, Java 25).
 * 결과 형식(빅 엔디언, {@link DataOutputStream}): int 열 수, int 행 수, double 서쪽 경도, double 북쪽 위도,
 * double 칸 크기(도), 이어서 short 높이(m)를 북쪽 행부터 서→동 순서로 행 수 × 열 수개.
 */
public class TerrainBuilder {

    private static final String SOURCE = "tools/map/source/ETOPO_2022_v1_15s_N45E120_surface.tif";
    private static final String OUTPUT = "src/main/resources/data/map/terrain.bin";
    private static final double TILE_WEST = 120.0;     // 원본의 서쪽 끝 경도 (GeoTIFF 기준점)
    private static final double TILE_NORTH = 45.0;     // 원본의 북쪽 끝 위도
    private static final int CELLS_PER_DEG = 240;      // 15초 = 1/240도
    private static final double WEST = 124.0;
    private static final double EAST = 132.0;
    private static final double SOUTH = 33.0;
    private static final double NORTH = 43.2;
    private static final int FACTOR = 2;               // 15초 → 30초
    private static final int SMOOTH_PASSES = 2;

    /**
     * 고도 파일을 만든다.
     *
     * @param args 쓰지 않음
     * @throws Exception 원본을 읽지 못했거나 결과를 쓰지 못한 경우
     */
    public static void main(String[] args) throws Exception {
        int x0 = (int) Math.round((WEST - TILE_WEST) * CELLS_PER_DEG);
        int y0 = (int) Math.round((TILE_NORTH - NORTH) * CELLS_PER_DEG);
        int cols = (int) Math.round((EAST - WEST) * CELLS_PER_DEG) / FACTOR;
        int rows = (int) Math.round((NORTH - SOUTH) * CELLS_PER_DEG) / FACTOR;
        int w = cols * FACTOR;
        float[] src = readRegion(x0, y0, w, rows * FACTOR);

        float[] h = new float[rows * cols];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double sum = 0;
                for (int dy = 0; dy < FACTOR; dy++) {
                    for (int dx = 0; dx < FACTOR; dx++) {
                        sum += src[(r * FACTOR + dy) * w + c * FACTOR + dx];
                    }
                }
                h[r * cols + c] = (float) Math.max(0, sum / (FACTOR * FACTOR));
            }
        }
        for (int i = 0; i < SMOOTH_PASSES; i++) {
            h = smooth(h, cols, rows);
        }
        write(h, cols, rows);
    }

    /**
     * GeoTIFF(리틀 엔디언, 타일, deflate, Predictor 3, float32 한 밴드)에서 사각형 범위만 읽는다.
     *
     * @param x0 범위 왼쪽 픽셀
     * @param y0 범위 위쪽 픽셀
     * @param w  범위 너비
     * @param h  범위 높이
     * @return 고도 (m), 행 우선
     * @throws IOException 형식이 예상과 다르거나 읽지 못한 경우
     * @throws DataFormatException 압축이 깨진 경우
     */
    private static float[] readRegion(int x0, int y0, int w, int h) throws IOException, DataFormatException {
        ByteBuffer file = ByteBuffer.wrap(Files.readAllBytes(Path.of(SOURCE))).order(ByteOrder.LITTLE_ENDIAN);
        if (file.getShort(0) != 0x4949) {
            throw new IOException("리틀 엔디언 TIFF가 아닙니다");
        }
        int ifd = file.getInt(4);
        int width = 0;
        int tileW = 0;
        int tileH = 0;
        int offsets = 0;
        int counts = 0;
        for (int i = 0, n = file.getShort(ifd) & 0xffff; i < n; i++) {
            int e = ifd + 2 + i * 12;
            int tag = file.getShort(e) & 0xffff;
            int value = file.getShort(e + 2) == 3 ? file.getShort(e + 8) & 0xffff : file.getInt(e + 8);
            switch (tag) {
                case 256 -> width = value;
                case 258, 259, 317, 339 -> expect(tag, value);
                case 322 -> tileW = value;
                case 323 -> tileH = value;
                case 324 -> offsets = value;
                case 325 -> counts = value;
                default -> {
                    // 그 밖의 태그(설명·좌표 정보 등)는 쓰지 않는다
                }
            }
        }
        int tilesAcross = (width + tileW - 1) / tileW;
        float[] out = new float[w * h];
        byte[] raw = new byte[tileW * tileH * 4];
        for (int ty = y0 / tileH; ty <= (y0 + h - 1) / tileH; ty++) {
            for (int tx = x0 / tileW; tx <= (x0 + w - 1) / tileW; tx++) {
                int index = ty * tilesAcross + tx;
                inflate(file, file.getInt(offsets + index * 4), file.getInt(counts + index * 4), raw);
                copyTile(raw, tileW, tileH, tx * tileW, ty * tileH, x0, y0, w, h, out);
            }
        }
        return out;
    }

    /**
     * 이 도구가 푸는 형식인지 태그 값을 확인한다.
     *
     * @param tag   태그 번호
     * @param value 값
     * @throws IOException 예상과 다른 경우
     */
    private static void expect(int tag, int value) throws IOException {
        int want = switch (tag) {
            case 258 -> 32;   // BitsPerSample
            case 259 -> 8;    // Compression: deflate
            case 317 -> 3;    // Predictor: 부동소수
            default -> 3;     // SampleFormat: IEEE 부동소수
        };
        if (value != want) {
            throw new IOException("TIFF 태그 " + tag + " 값이 " + value + "입니다 (" + want + "이어야 함)");
        }
    }

    /**
     * 타일 하나의 deflate 압축을 푼다.
     *
     * @param file   파일 전체
     * @param offset 타일 위치
     * @param length 압축된 길이
     * @param raw    푼 바이트를 받을 곳 (타일 크기)
     * @throws DataFormatException 압축이 깨진 경우
     */
    private static void inflate(ByteBuffer file, int offset, int length, byte[] raw) throws DataFormatException {
        Inflater inflater = new Inflater();
        inflater.setInput(file.array(), offset, length);
        int done = 0;
        while (done < raw.length && !inflater.finished()) {
            done += inflater.inflate(raw, done, raw.length - done);
        }
        inflater.end();
    }

    /**
     * 부동소수 예측(Predictor 3)을 되돌려 타일의 float 값을 만들고, 범위 안 칸만 결과에 옮긴다.
     * 한 행은 바이트 단위 차분이 걸려 있고, 차분을 되돌리면 [모든 칸의 최상위 바이트][다음 바이트]…[최하위 바이트] 순서다.
     *
     * @param raw   압축을 푼 타일 바이트
     * @param tileW 타일 너비
     * @param tileH 타일 높이
     * @param left  타일 왼쪽 픽셀 (원본 기준)
     * @param top   타일 위쪽 픽셀 (원본 기준)
     * @param x0    범위 왼쪽 픽셀
     * @param y0    범위 위쪽 픽셀
     * @param w     범위 너비
     * @param h     범위 높이
     * @param out   결과
     */
    private static void copyTile(byte[] raw, int tileW, int tileH, int left, int top,
                                 int x0, int y0, int w, int h, float[] out) {
        int rowBytes = tileW * 4;
        for (int r = 0; r < tileH; r++) {
            int base = r * rowBytes;
            for (int i = 1; i < rowBytes; i++) {
                raw[base + i] += raw[base + i - 1];
            }
            int y = top + r - y0;
            if (y < 0 || y >= h) {
                continue;
            }
            for (int c = 0; c < tileW; c++) {
                int x = left + c - x0;
                if (x < 0 || x >= w) {
                    continue;
                }
                int bits = (raw[base + c] & 0xff) << 24 | (raw[base + tileW + c] & 0xff) << 16
                        | (raw[base + 2 * tileW + c] & 0xff) << 8 | (raw[base + 3 * tileW + c] & 0xff);
                out[y * w + x] = Float.intBitsToFloat(bits);
            }
        }
    }

    /**
     * 칸마다 둘레 3×3 칸의 평균을 낸다 (가장자리는 있는 칸만).
     *
     * @param h    높이
     * @param cols 열 수
     * @param rows 행 수
     * @return 다듬은 높이
     */
    private static float[] smooth(float[] h, int cols, int rows) {
        float[] out = new float[h.length];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double sum = 0;
                int n = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int rr = r + dy;
                        int cc = c + dx;
                        if (rr >= 0 && rr < rows && cc >= 0 && cc < cols) {
                            sum += h[rr * cols + cc];
                            n++;
                        }
                    }
                }
                out[r * cols + c] = (float) (sum / n);
            }
        }
        return out;
    }

    /**
     * 결과 파일을 쓴다.
     *
     * @param h    높이 (m)
     * @param cols 열 수
     * @param rows 행 수
     * @throws IOException 쓰지 못한 경우
     */
    private static void write(float[] h, int cols, int rows) throws IOException {
        float max = 0;
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(OUTPUT)))) {
            out.writeInt(cols);
            out.writeInt(rows);
            out.writeDouble(WEST);
            out.writeDouble(NORTH);
            out.writeDouble(1.0 * FACTOR / CELLS_PER_DEG);
            for (float v : h) {
                out.writeShort(Math.round(v));
                max = Math.max(max, v);
            }
        }
        System.out.printf("%s: %d × %d칸, 최고 %.0fm%n", OUTPUT, cols, rows, max);
    }
}
