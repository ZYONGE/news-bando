package com.newsbando.region;

/**
 * 지역 하나 (DB region 테이블의 한 행).
 *
 * @param code       지역 코드 (GeoJSON과 DB에서 같은 값)
 * @param name       지역 이름 (예: "수원시")
 * @param level      단계 코드: "sido", "sigungu", "gu"
 * @param parentCode 상위 지역 코드, 시·도면 null
 */
public record Region(String code, String name, String level, String parentCode) {
}
