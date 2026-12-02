package com.newsbando.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.Transparency;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import com.newsbando.region.RegionDirectory;

/**
 * 들어간 지역들의 이름 글씨. 글씨 이미지는 단계·화면 배율이 바뀔 때만 만들고, 자리는 카메라가 바뀔 때만 다시 정한다.
 */
final class RegionLabels {
    private static final Color LABEL = new Color(0x36412e);     // 지역 색 위에서 명암비 4.5:1 이상 (음영이 진한 곳 포함)
    private static final Stroke LABEL_HALO = new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final double LABEL_PAD = 3;                   // 글씨 이미지 둘레 여백 (흰 테두리와 글자 삐침 자리)

    private List<Label> labels = List.of();       // 들어간 지역의 이름 글씨
    private double scale;                         // 이름 글씨 이미지를 만든 화면 배율
    private List<LabelPlacer.Box> boxes = List.of();   // 이름 자리 (화면 좌표)
    private double[] key;                         // 이름 자리를 정한 카메라 (바뀌면 자리를 다시 정한다)

    /**
     * 지역 이름 글씨 하나. 흰 테두리를 두른 글씨를 작은 이미지에 미리 그려 두고, 매 프레임에는 이 이미지만 붙인다.
     *
     * @param region 지역
     * @param sprite 글씨 이미지 (기기 픽셀 크기, 이미지 가운데가 글씨 가운데)
     * @param w      글씨 너비 (겹침 판단용, 화면 px)
     * @param h      글씨 높이 (겹침 판단용, 화면 px)
     */
    private record Label(MapRegion region, BufferedImage sprite, double w, double h) {
    }

    /**
     * 글씨 이미지를 만든 화면 배율을 돌려준다 (모니터를 옮겨 배율이 바뀌었는지 볼 때 씀).
     *
     * @return 화면 배율, 아직 만들지 않았으면 0
     */
    double scale() {
        return scale;
    }

    /**
     * 들어간 지역들의 이름 글씨 이미지를 미리 만든다. 단계나 화면 배율이 바뀔 때만 부른다.
     *
     * @param regions     들어간 지역들
     * @param baseFont    패널 글꼴 (크기는 12로 바꿔 씀)
     * @param deviceScale 화면 배율 (레티나 2)
     * @param gc          화면 장치 설정, 아직 화면에 붙기 전이면 null
     */
    void make(List<MapRegion> regions, Font baseFont, double deviceScale, GraphicsConfiguration gc) {
        Font font = baseFont.deriveFont(Font.PLAIN, 12f);
        FontRenderContext frc = new FontRenderContext(null, true, true);
        List<Label> list = new ArrayList<>();
        for (MapRegion r : regions) {
            GlyphVector gv = font.createGlyphVector(frc, RegionDirectory.shortName(r.name()));
            Rectangle2D box = gv.getLogicalBounds();
            Shape outline = gv.getOutline((float) -box.getCenterX(), (float) -box.getCenterY());
            list.add(new Label(r, sprite(outline, box.getWidth(), box.getHeight(), deviceScale, gc), box.getWidth(), box.getHeight()));
        }
        labels = list;
        scale = deviceScale;
        key = null;   // 글씨가 바뀌었으니 자리를 다시 정한다
    }

    /**
     * 글씨 하나를 흰 테두리와 함께 투명 이미지에 그린다 (화면 배율만큼 크게 그려 레티나에서도 선명하다).
     *
     * @param outline     가운데가 (0, 0)인 글씨 모양
     * @param w           글씨 너비
     * @param h           글씨 높이
     * @param deviceScale 화면 배율
     * @param gc          화면 장치 설정, 없으면 null
     * @return 글씨 이미지
     */
    private static BufferedImage sprite(Shape outline, double w, double h, double deviceScale, GraphicsConfiguration gc) {
        int pw = (int) Math.ceil((w + LABEL_PAD * 2) * deviceScale);
        int ph = (int) Math.ceil((h + LABEL_PAD * 2) * deviceScale);
        BufferedImage sprite = gc != null
                ? gc.createCompatibleImage(pw, ph, Transparency.TRANSLUCENT)   // 형식 변환 없이 바로 붙일 수 있어 빠르다
                : new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);      // 아직 화면에 붙기 전
        Graphics2D g = sprite.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(deviceScale, deviceScale);
            g.translate(pw / deviceScale / 2, ph / deviceScale / 2);
            g.setStroke(LABEL_HALO);
            g.setColor(Color.WHITE);
            g.draw(outline);
            g.setColor(LABEL);
            g.fill(outline);
        } finally {
            g.dispose();
        }
        return sprite;
    }

    /**
     * 들어간 지역마다 짧은 이름을 지형 위 자리에 적는다. 글씨 크기는 확대해도 그대로이고, 겹치면 가까운 빈자리로 옮기거나 숨긴다.
     * 자리는 카메라가 바뀔 때만 다시 정하고, 글씨는 미리 만든 이미지를 붙인다.
     *
     * @param g2          그래픽 컨텍스트
     * @param cameraKey   지금 카메라·패널 크기 (마지막과 같으면 자리를 다시 정하지 않음)
     * @param toScreen    지도 좌표를 지형 높이에 올려 화면 좌표로 바꾸는 함수 (카메라 뒤이면 null)
     * @param width       패널 너비
     * @param height      패널 높이
     * @param deviceScale 화면 배율
     */
    void paint(Graphics2D g2, double[] cameraKey, Function<Point2D, Point2D> toScreen, int width, int height, double deviceScale) {
        if (!Arrays.equals(cameraKey, key)) {
            place(toScreen);
            key = cameraKey;
        }
        for (int i = 0; i < boxes.size(); i++) {
            LabelPlacer.Box b = boxes.get(i);
            double x = b.x;
            double y = b.y;
            if (b.hidden || x < -b.w || y < -b.h || x > width + b.w || y > height + b.h) {
                continue;
            }
            BufferedImage sprite = labels.get(i).sprite();
            double sw = sprite.getWidth() / deviceScale;
            double sh = sprite.getHeight() / deviceScale;
            g2.drawImage(sprite, (int) Math.round(x - sw / 2), (int) Math.round(y - sh / 2),
                    (int) Math.round(sw), (int) Math.round(sh), null);
        }
    }

    /**
     * 지금 카메라로 이름 자리를 정한다. 이름 기준점을 지형 높이에 올려 투영한 뒤 겹침을 푼다. 카메라 뒤에 있는 이름은 숨긴다.
     *
     * @param toScreen 지도 좌표를 화면 좌표로 바꾸는 함수 (카메라 뒤이면 null)
     */
    private void place(Function<Point2D, Point2D> toScreen) {
        List<LabelPlacer.Box> list = new ArrayList<>();
        for (Label label : labels) {
            Point2D p = toScreen.apply(label.region().label());
            list.add(new LabelPlacer.Box(p == null ? -1e6 : p.getX(), p == null ? -1e6 : p.getY(), label.w(), label.h()));
        }
        LabelPlacer.place(list);
        boxes = list;
    }
}
