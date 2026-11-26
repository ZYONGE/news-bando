package com.newsbando.map;

import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

/**
 * 지도에 그리는 지역 하나 (GeoJSON Feature 하나). 좌표는 메르카토르로 투영한 "지도 좌표"다.
 *
 * @param code       지역 코드
 * @param name       지역 이름
 * @param level      "nation", "sido", "sigungu", "gu"
 * @param parentCode 상위 지역 코드, 없으면 null
 * @param shape      경계 도형 (지도 좌표)
 * @param label      이름을 적을 안쪽 기준점 (지도 좌표)
 * @param bounds     경계 도형을 감싸는 사각형 (지도 좌표)
 */
public record MapRegion(String code, String name, String level, String parentCode,
                        Path2D shape, Point2D label, Rectangle2D bounds) {

    /**
     * 같은 지역인지(코드와 단계가 같은지) 알려 준다. 단계마다 레이어가 달라 같은 지역도 객체가 다르다.
     *
     * @param other 비교할 지역
     * @return 같은 지역이면 true
     */
    public boolean sameAs(MapRegion other) {
        return other != null && code.equals(other.code) && level.equals(other.level);
    }
}
