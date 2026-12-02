package com.newsbando.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.newsbando.map.GeoJsonReader;
import com.newsbando.map.MapRegion;

/**
 * 앱 아이콘: 투명 바탕에 한반도 실루엣 (D-043). 창 제목줄·작업 표시줄 아이콘으로 쓰고,
 * 배포판의 .ico도 같은 그림으로 만든다 ({@code tools/dist/IconBuilder.java}).
 */
public final class AppIcon {

    /** 아이콘 크기(px). Windows가 화면 배율에 맞는 크기를 고른다. */
    public static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private static final String PENINSULA = "/data/map/peninsula.geojson";
    private static final Color FILL = new Color(0xd4eabf);   // 지도의 한반도 색 (MapPanel.REGION_FILL)
    private static final Color STROKE = new Color(0x55664a); // 지도의 경계선 색 (MapPanel.REGION_STROKE)
    private static final double PADDING = 0.04;              // 가장자리 여백 비율
    private static final float SEAM = 1.5f;                  // 남북 경계의 가는 틈을 채우는 선 두께(px). 지도 데이터의 남북 경계가 딱 맞닿지 않는다

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private AppIcon() {
    }

    /**
     * 0단계 지도(남한·북한)를 읽어 크기별 아이콘을 그린다.
     *
     * @return {@link #SIZES} 순서의 아이콘 그림
     * @throws IOException 지도 파일을 읽지 못한 경우
     */
    public static List<BufferedImage> load() throws IOException {
        List<MapRegion> nation;
        try (BufferedReader reader = Resources.reader(PENINSULA)) {
            nation = GeoJsonReader.read(reader);
        }
        List<BufferedImage> images = new ArrayList<>();
        for (int size : SIZES) {
            images.add(draw(nation, size));
        }
        return images;
    }

    /**
     * 한반도를 정사각형 투명 그림 가운데에 그린다. 두꺼운 테두리를 먼저 그리고 그 위를 채워,
     * 채우기가 테두리의 안쪽 절반을 덮게 한다. 그래서 남북 사이 안쪽 경계선은 덮여 사라지고 바깥 해안선만 남는다.
     *
     * @param nation 0단계 지역 (남한·북한, 지도 좌표)
     * @param size   그림 한 변(px)
     * @return 그린 그림
     */
    private static BufferedImage draw(List<MapRegion> nation, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        float stroke = Math.max(1f, size / 56f);   // 보이는 테두리 두께(px)
        Rectangle2D box = (Rectangle2D) nation.get(0).bounds().clone();
        nation.forEach(r -> box.add(r.bounds()));
        double scale = (size * (1 - 2 * PADDING) - stroke) / Math.max(box.getWidth(), box.getHeight());
        g.translate(size / 2.0, size / 2.0);
        g.scale(scale, scale);
        g.translate(-box.getCenterX(), -box.getCenterY());

        g.setColor(STROKE);
        g.setStroke(new BasicStroke((float) ((2 * stroke + SEAM) / scale), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        nation.forEach(r -> g.draw(r.shape()));
        g.setColor(FILL);
        g.setStroke(new BasicStroke((float) (SEAM / scale)));
        for (MapRegion r : nation) {
            g.fill(r.shape());
            g.draw(r.shape());   // 맞닿은 경계의 가는 틈까지 채운다
        }
        g.dispose();
        return image;
    }
}
