package com.newsbando.region;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * DB region 테이블에서 지역 목록을 읽는다.
 */
public final class RegionDao {

    private static final String FIND_ALL = "SELECT code, name, level_code, parent_code FROM region";

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private RegionDao() {
    }

    /**
     * 모든 지역을 읽는다.
     *
     * @param conn DB 연결
     * @return 지역 목록
     * @throws SQLException 조회하지 못한 경우
     */
    public static List<Region> findAll(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(FIND_ALL)) {
            List<Region> regions = new ArrayList<>();
            while (rs.next()) {
                regions.add(new Region(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
            }
            return regions;
        }
    }
}
