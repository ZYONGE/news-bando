package com.newsbando.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 지역 이름 글씨가 서로 겹치지 않게 자리를 정한다.
 * 앞에서부터 차례로 놓고, 이미 놓은 글씨와 겹치면 원래 자리에서 가까운 빈자리(위·아래 반 줄씩, 옆으로 반 글자씩)로 옮긴다.
 * 가까이에 빈자리가 없으면 그 글씨는 숨긴다 (이름은 툴팁으로 알 수 있다). 겹치지 않는 글씨는 움직이지 않는다.
 */
final class LabelPlacer {

    /** 글씨 사이 최소 가로 간격 (px) */
    private static final double GAP = 4;
    /** 겹친 글씨를 위·아래로 옮겨 볼 최대 칸 수 (한 칸 = 반 줄) */
    private static final int MAX_SHIFT = 6;

    /**
     * 글씨 상자 하나. x·y는 글씨 가운데 화면 좌표다.
     */
    static final class Box {
        double x;
        double y;
        final double w;
        final double h;
        boolean hidden;

        /**
         * 글씨 상자를 만든다.
         *
         * @param x 가운데 x
         * @param y 가운데 y
         * @param w 너비
         * @param h 높이
         */
        Box(double x, double y, double w, double h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private LabelPlacer() {
    }

    /**
     * 글씨 상자들의 자리를 정한다. 각 상자의 x·y·hidden을 고친다.
     *
     * @param boxes 글씨 상자 목록 (앞의 것이 먼저 자리를 차지한다)
     */
    static void place(List<Box> boxes) {
        List<Box> placed = new ArrayList<>();
        for (Box box : boxes) {
            double x0 = box.x;
            double y0 = box.y;
            box.hidden = true;
            for (double[] o : offsets(box.w, box.h)) {
                box.x = x0 + o[0];
                box.y = y0 + o[1];
                if (placed.stream().noneMatch(p -> overlap(box, p))) {
                    box.hidden = false;
                    break;
                }
            }
            if (box.hidden) {
                box.x = x0;
                box.y = y0;
            } else {
                placed.add(box);
            }
        }
    }

    /**
     * 겹친 글씨를 옮겨 볼 자리(원래 자리에서의 [dx, dy])를 가까운 순서로 돌려준다.
     *
     * @param w 글씨 너비
     * @param h 글씨 높이
     * @return [dx, dy] 목록, 첫 항목은 [0, 0]
     */
    private static List<double[]> offsets(double w, double h) {
        List<double[]> list = new ArrayList<>();
        for (int i = -MAX_SHIFT; i <= MAX_SHIFT; i++) {
            for (int j = -2; j <= 2; j++) {
                list.add(new double[] {j * (w / 2 + GAP), i * h / 2});
            }
        }
        list.sort(Comparator.comparingDouble(o -> Math.hypot(o[0], o[1])));
        return list;
    }

    /**
     * 두 글씨 상자가 겹치는지 알려 준다.
     *
     * @param a 글씨 상자
     * @param b 글씨 상자
     * @return 겹치면 true
     */
    private static boolean overlap(Box a, Box b) {
        return Math.abs(a.x - b.x) < (a.w + b.w) / 2 + GAP && Math.abs(a.y - b.y) < (a.h + b.h) / 2;
    }
}
