import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

import com.newsbando.app.AppIcon;

/**
 * 한반도 실루엣 앱 아이콘(.ico)을 만드는 개발 도구 (배포판용, 프로그램에는 들어가지 않음).
 *
 * <p>그림은 프로그램의 창 아이콘과 같은 {@link AppIcon}으로 그리고, 크기별 그림을 Windows 아이콘 파일 하나로 묶는다.
 * 실행 JAR이 클래스패스에 있어야 한다 (JDK 25).
 *
 * <p>사용: {@code java -cp target/newsbando.jar tools/dist/IconBuilder.java <출력 .ico>}
 */
public class IconBuilder {

    /**
     * 아이콘 파일을 만든다.
     *
     * @param args 출력 .ico 경로
     * @throws IOException 지도 파일을 읽거나 아이콘을 쓰지 못한 경우
     */
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.err.println("사용: java -cp target/newsbando.jar tools/dist/IconBuilder.java <출력 .ico>");
            System.exit(1);
        }
        writeIco(AppIcon.load(), Path.of(args[0]));
        System.out.println("아이콘: " + args[0]);
    }

    /**
     * 그림들을 .ico 파일 하나로 쓴다. 256px은 PNG로, 그보다 작은 것은 여러 Windows 도구가
     * 읽을 수 있게 32비트 비트맵(BMP)으로 담는다.
     *
     * @param images 크기별 그림 (한 변 256px 이하)
     * @param out 출력 경로
     * @throws IOException 쓰지 못한 경우
     */
    private static void writeIco(List<BufferedImage> images, Path out) throws IOException {
        List<byte[]> entries = new ArrayList<>();
        for (BufferedImage image : images) {
            if (image.getWidth() >= 256) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ImageIO.write(image, "png", bytes);
                entries.add(bytes.toByteArray());
            } else {
                entries.add(toBitmap(image));
            }
        }
        int headerSize = 6 + 16 * images.size();
        int total = headerSize + entries.stream().mapToInt(e -> e.length).sum();
        ByteBuffer buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buf.putShort((short) 0).putShort((short) 1).putShort((short) images.size());
        int offset = headerSize;
        for (int i = 0; i < images.size(); i++) {
            int size = images.get(i).getWidth();
            buf.put((byte) (size >= 256 ? 0 : size)).put((byte) (size >= 256 ? 0 : size)); // 256은 0으로 적음
            buf.put((byte) 0).put((byte) 0);                  // 팔레트 색 수, 예약
            buf.putShort((short) 1).putShort((short) 32);     // 색 평면, 픽셀당 비트
            buf.putInt(entries.get(i).length).putInt(offset);
            offset += entries.get(i).length;
        }
        for (byte[] entry : entries) {
            buf.put(entry);
        }
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.write(out, buf.array());
    }

    /**
     * 그림을 아이콘용 32비트 비트맵으로 바꾼다: 머리(BITMAPINFOHEADER) + 아래 줄부터 BGRA 픽셀 +
     * 투명 마스크(알파를 쓰므로 모두 0).
     *
     * @param image 정사각형 그림
     * @return 아이콘 항목 바이트
     */
    private static byte[] toBitmap(BufferedImage image) {
        int size = image.getWidth();
        int maskRow = ((size + 31) / 32) * 4; // 1비트 마스크 한 줄, 4바이트 단위로 맞춤
        ByteBuffer buf = ByteBuffer.allocate(40 + size * size * 4 + maskRow * size).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(40).putInt(size).putInt(size * 2);     // 머리 크기, 너비, 높이(그림 + 마스크)
        buf.putShort((short) 1).putShort((short) 32);     // 색 평면, 픽셀당 비트
        buf.putInt(0).putInt(size * size * 4);            // 압축 없음, 픽셀 바이트 수
        buf.putInt(0).putInt(0).putInt(0).putInt(0);      // 해상도·팔레트 (쓰지 않음)
        for (int y = size - 1; y >= 0; y--) {
            for (int x = 0; x < size; x++) {
                int argb = image.getRGB(x, y);
                buf.put((byte) argb).put((byte) (argb >> 8)).put((byte) (argb >> 16)).put((byte) (argb >>> 24));
            }
        }
        return buf.array(); // 마스크 자리는 allocate가 0으로 채움
    }
}
