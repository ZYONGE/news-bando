package com.newsbando.region;

/**
 * 지역 하나 (regions.csv의 한 줄, DB region 테이블의 한 행).
 *
 * @param code       지역 코드 (GeoJSON, regions.csv, DB에서 같은 값)
 * @param name       지역 이름 (예: "수원시")
 * @param level      단계: "sido", "sigungu", "gu"
 * @param parentCode 상위 지역 코드, 시·도면 null
 */
public record Region(String code, String name, String level, String parentCode) {

    /**
     * 단계를 위에서부터의 순서로 돌려준다. 상위 지역을 먼저 DB에 넣을 때 쓴다.
     *
     * @return sido 0, sigungu 1, gu 2
     */
    public int levelOrder() {
        return switch (level) {
            case "sido" -> 0;
            case "sigungu" -> 1;
            default -> 2;
        };
    }
}
