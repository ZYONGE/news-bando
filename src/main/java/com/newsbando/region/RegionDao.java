package com.newsbando.region;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;

/**
 * DB region 테이블에 지역 목록을 저장한다.
 */
public final class RegionDao {

    /** 코드가 같은 행이 있으면 고치고, 없으면 넣는다 (H2 MERGE) */
    private static final String UPSERT = "MERGE INTO region (code, name, level, parent_code) KEY (code) VALUES (?, ?, ?, ?)";

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private RegionDao() {
    }

    /**
     * 지역 목록을 넣거나 고친다(upsert). 상위 지역(외래 키 대상)이 먼저 들어가도록 시·도 → 시·군·구 → 구 순서로 넣는다.
     * 트랜잭션은 부르는 쪽이 관리한다.
     *
     * @param conn    DB 연결
     * @param regions 지역 목록
     * @throws SQLException 저장하지 못한 경우
     */
    public static void upsertAll(Connection conn, List<Region> regions) throws SQLException {
        List<Region> ordered = regions.stream().sorted(Comparator.comparingInt(Region::levelOrder)).toList();
        try (PreparedStatement ps = conn.prepareStatement(UPSERT)) {
            for (Region r : ordered) {
                ps.setString(1, r.code());
                ps.setString(2, r.name());
                ps.setString(3, r.level());
                ps.setString(4, r.parentCode());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
