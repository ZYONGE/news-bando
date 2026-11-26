package com.newsbando.region;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 지역 코드로 지역 이름·경로를 찾는다. (예: 41111 → "경기도 › 수원시 › 장안구")
 */
public final class RegionDirectory {

    private static final Pattern SIDO_SUFFIX = Pattern.compile("(특별자치시|특별자치도|통합특별시|특별시|광역시)$");
    private static final Pattern NORTH_SOUTH_DO = Pattern.compile("^(충청|전라|경상)(북|남)도$");
    private static final Pattern DO_SUFFIX = Pattern.compile("^(.+)도$");

    private final Map<String, Region> byCode = new HashMap<>();

    /**
     * 지역 목록으로 찾아보기 표를 만든다.
     *
     * @param regions 지역 목록 (regions.csv)
     */
    public RegionDirectory(List<Region> regions) {
        regions.forEach(r -> byCode.put(r.code(), r));
    }

    /**
     * 쓸 수 있는 지역 코드 전체를 돌려준다.
     *
     * @return 지역 코드 집합
     */
    public Set<String> codes() {
        return Collections.unmodifiableSet(byCode.keySet());
    }

    /**
     * 지역의 상위 지역부터 차례로 이름을 이어 경로를 만든다. (예: "경기도 › 수원시 › 장안구")
     *
     * @param code 지역 코드
     * @return 경로, 모르는 코드면 코드 그대로
     */
    public String path(String code) {
        List<String> names = new ArrayList<>();
        Region r = byCode.get(code);
        while (r != null) {
            names.add(0, r.name());
            r = parentOf(r);
        }
        return names.isEmpty() ? code : String.join(" › ", names);
    }

    /**
     * 뉴스 목록에 쓸 짧은 지역 표시를 만든다. 시·도는 이름, 시·군·구는 "경기 수원시", 구는 "수원시 장안구".
     *
     * @param code 지역 코드
     * @return 짧은 지역 표시, 모르는 코드면 코드 그대로
     */
    public String label(String code) {
        Region r = byCode.get(code);
        if (r == null) {
            return code;
        }
        Region parent = parentOf(r);
        if (parent == null) {
            return r.name();
        }
        return ("gu".equals(r.level()) ? parent.name() : shortName(parent.name())) + " " + r.name();
    }

    /**
     * 지역의 상위 지역을 찾는다.
     *
     * @param region 지역
     * @return 상위 지역, 시·도이거나 상위 지역을 모르면 null
     */
    private Region parentOf(Region region) {
        return region.parentCode() == null ? null : byCode.get(region.parentCode());
    }

    /**
     * 지도·목록에 쓸 짧은 이름을 만든다. (예: "전남광주통합특별시" → "전남광주", "충청북도" → "충북", "경기도" → "경기")
     *
     * @param name 지역 이름
     * @return 짧은 이름
     */
    public static String shortName(String name) {
        String s = SIDO_SUFFIX.matcher(name).replaceFirst("");
        Matcher m = NORTH_SOUTH_DO.matcher(s);
        if (m.matches()) {
            return m.group(1).charAt(0) + m.group(2);
        }
        return DO_SUFFIX.matcher(s).replaceFirst("$1");
    }
}
