package com.newsbando.map;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * DB map_layer 테이블에서 화면 단계마다 읽을 GeoJSON 파일 이름을 읽는다.
 */
public final class MapLayerDao {

    private static final String FIND_FILES = "SELECT file_name FROM map_layer ORDER BY stage";

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private MapLayerDao() {
    }

    /**
     * 0단계부터 차례로 GeoJSON 파일 이름을 돌려준다.
     *
     * @param conn DB 연결
     * @return 파일 이름 목록 (예: "sido.geojson")
     * @throws SQLException 조회하지 못한 경우
     */
    public static List<String> findFileNames(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(FIND_FILES)) {
            List<String> files = new ArrayList<>();
            while (rs.next()) {
                files.add(rs.getString(1));
            }
            return files;
        }
    }
}
