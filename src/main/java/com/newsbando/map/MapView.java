package com.newsbando.map;

import java.util.ArrayList;
import java.util.List;

/**
 * 지금 보고 있는 단계.
 * 0 한반도 → 1 대한민국(시·도) → 2 시·도 안(시·군·구) → 3 특례시 안(일반구)
 *
 * @param level 단계 0~3
 * @param sido  2·3단계에서 들어간 시·도, 아니면 null
 * @param city  3단계에서 들어간 특례시, 아니면 null
 */
public record MapView(int level, MapRegion sido, MapRegion city) {

    /** 0단계: 한반도 전체 */
    public static final MapView PENINSULA = new MapView(0, null, null);
    /** 1단계: 대한민국 (첫 화면) */
    public static final MapView KOREA = new MapView(1, null, null);
    /** 단계 이름 */
    private static final String[] LEVEL_NAMES = {"한반도", "시·도", "시·군·구", "구"};

    /**
     * 한 단계 위를 돌려준다.
     *
     * @return 위 단계, 0단계이면 null
     */
    public MapView parent() {
        return switch (level) {
            case 3 -> new MapView(2, sido, null);
            case 2 -> KOREA;
            case 1 -> PENINSULA;
            default -> null;
        };
    }

    /**
     * 지금 단계에서 들어가 있는 지역(2단계는 시·도, 3단계는 특례시)을 돌려준다.
     *
     * @return 들어간 지역, 0·1단계는 null
     */
    public MapRegion entered() {
        return city != null ? city : sido;
    }

    /**
     * 현재 위치를 위에서부터 이름 목록으로 돌려준다. (예: 한반도, 대한민국, 경기도, 수원시)
     *
     * @return 이름 목록
     */
    public List<String> path() {
        List<String> names = new ArrayList<>(List.of("한반도"));
        if (level >= 1) {
            names.add("대한민국");
        }
        if (sido != null) {
            names.add(sido.name());
        }
        if (city != null) {
            names.add(city.name());
        }
        return names;
    }

    /**
     * 단계 이름을 돌려준다. (예: "시·군·구")
     *
     * @return 단계 이름
     */
    public String levelName() {
        return LEVEL_NAMES[level];
    }

    /**
     * 같은 단계·같은 지역인지 알려 준다.
     *
     * @param other 비교할 단계
     * @return 같으면 true
     */
    public boolean sameAs(MapView other) {
        return other != null && level == other.level
                && sameRegion(sido, other.sido) && sameRegion(city, other.city);
    }

    /**
     * 두 지역이 같은지(둘 다 null이어도 같음) 알려 준다.
     *
     * @param a 지역
     * @param b 지역
     * @return 같으면 true
     */
    private static boolean sameRegion(MapRegion a, MapRegion b) {
        return a == null ? b == null : a.sameAs(b);
    }
}
