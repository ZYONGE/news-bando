package com.newsbando.map;

import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 단계별 지도 레이어 네 개. 단계마다 단순화 비율이 달라, 한 화면에는 한 레이어만 그린다.
 *
 * @param nation  0단계: 대한민국(00)·북한(99) 두 덩어리
 * @param sido    1단계: 시·도 + 북한
 * @param sigungu 2단계: 전국 시·군·구 + 세종·북한
 * @param gu      3단계: 특례시 일반구 + 그 밖의 시·군·구 + 세종·북한
 */
public record MapLayers(List<MapRegion> nation, List<MapRegion> sido, List<MapRegion> sigungu, List<MapRegion> gu) {

    /** 하위 지역이 없는 시·도: 세종, 북한 */
    private static final Set<String> NO_CHILD_SIDO = Set.of("36", "99");
    /** 북한 지역 코드 */
    public static final String NORTH = "99";

    /**
     * 단계 번호에 맞는 레이어를 돌려준다.
     *
     * @param level 0~3
     * @return 그 단계의 지역 목록
     */
    public List<MapRegion> layer(int level) {
        return switch (level) {
            case 0 -> nation;
            case 1 -> sido;
            case 2 -> sigungu;
            default -> gu;
        };
    }

    /**
     * 일반구가 있는 특례시 코드를 모은다 (3단계 레이어의 구가 가리키는 상위 코드).
     *
     * @return 특례시 코드 집합
     */
    public Set<String> specialCities() {
        return gu.stream().filter(r -> "gu".equals(r.level())).map(MapRegion::parentCode).collect(Collectors.toSet());
    }

    /**
     * 지역에 하위 지역(들어갈 단계)이 있는지 알려 준다.
     *
     * @param region        지역
     * @param specialCities 특례시 코드 집합
     * @return 하위 지역이 있으면 true
     */
    public static boolean hasChildren(MapRegion region, Set<String> specialCities) {
        return switch (region.level()) {
            case "nation" -> !NORTH.equals(region.code());
            case "sido" -> !NO_CHILD_SIDO.contains(region.code());
            case "sigungu" -> specialCities.contains(region.code());
            default -> false;
        };
    }

    /**
     * 시·도 코드로 1단계 시·도를 찾는다.
     *
     * @param code 시·도 코드
     * @return 시·도, 없으면 null
     */
    public MapRegion findSido(String code) {
        return findByCode(sido, code);
    }

    /**
     * 시·군·구 코드로 2단계 시·군·구를 찾는다.
     *
     * @param code 시·군·구 코드
     * @return 시·군·구, 없으면 null
     */
    public MapRegion findSigungu(String code) {
        return findByCode(sigungu, code);
    }

    /**
     * 지역 목록에서 코드가 같은 첫 지역을 찾는다.
     *
     * @param regions 찾을 지역 목록
     * @param code    지역 코드
     * @return 지역, 없으면 null
     */
    private static MapRegion findByCode(List<MapRegion> regions, String code) {
        return regions.stream().filter(r -> r.code().equals(code)).findFirst().orElse(null);
    }

    /**
     * 0단계(한반도 전체)를 감싸는 사각형.
     *
     * @return 지도 좌표의 사각형
     */
    public Rectangle2D peninsulaBounds() {
        return union(nation);
    }

    /**
     * 1단계 화면(북한을 뺀 시·도 전체)을 감싸는 사각형.
     *
     * @return 지도 좌표의 사각형
     */
    public Rectangle2D southBounds() {
        return union(sido.stream().filter(r -> !NORTH.equals(r.code())).toList());
    }

    /**
     * 지역들을 모두 감싸는 사각형을 만든다.
     *
     * @param regions 지역 목록 (비어 있지 않음)
     * @return 지도 좌표의 사각형
     */
    private static Rectangle2D union(List<MapRegion> regions) {
        Rectangle2D box = (Rectangle2D) regions.get(0).bounds().clone();
        regions.forEach(r -> box.add(r.bounds()));
        return box;
    }
}
