package com.newsbando.news;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.newsbando.db.Database;

/**
 * DB headline 테이블을 조회하고 저장한다.
 */
public final class NewsDao {

    /** 두 조회가 같이 쓰는 검색어·분야 조건과 정렬 (날짜 최신순, 같은 날짜는 파일에 적힌 순서) */
    private static final String FILTER_AND_ORDER = """
            WHERE h.title LIKE ? AND (? = '' OR h.category = ?)
            ORDER BY h.news_date DESC, h.file_order""";

    /** 지역과 그 하위 지역 전체의 헤드라인. 하위 지역 코드는 WITH RECURSIVE로 모은다. */
    private static final String IN_SCOPE = """
            WITH RECURSIVE scope (code) AS (
                SELECT code FROM region WHERE code = ?
                UNION ALL
                SELECT r.code FROM region r JOIN scope s ON r.parent_code = s.code
            )
            SELECT h.region_code, h.news_date, h.press, h.category, h.title
            FROM headline h JOIN scope s ON h.region_code = s.code
            """ + FILTER_AND_ORDER;

    /** 전체 지역의 헤드라인 */
    private static final String ALL = """
            SELECT h.region_code, h.news_date, h.press, h.category, h.title
            FROM headline h
            """ + FILTER_AND_ORDER;

    private static final String INSERT = """
            INSERT INTO headline (region_code, news_date, press, category, title, file_order)
            VALUES (?, ?, ?, ?, ?, ?)""";

    private final Database db;

    /**
     * 조회에 쓸 DB를 받아 객체를 만든다.
     *
     * @param db DB 접속 정보
     */
    public NewsDao(Database db) {
        this.db = db;
    }

    /**
     * 지역(과 하위 지역 전체)의 헤드라인을 날짜 최신순(같은 날짜는 파일에 적힌 순서)으로 찾는다.
     *
     * @param regionCode 지역 코드, null이면 전체 지역
     * @param keyword    제목에 들어간 검색어, 빈 문자열이면 거르지 않음
     * @param category   분야, 빈 문자열이면 거르지 않음
     * @return 헤드라인 목록
     * @throws SQLException 조회하지 못한 경우
     */
    public List<Headline> find(String regionCode, String keyword, String category) throws SQLException {
        try (Connection conn = db.open();
             PreparedStatement ps = conn.prepareStatement(regionCode == null ? ALL : IN_SCOPE)) {
            int i = 1;
            if (regionCode != null) {
                ps.setString(i++, regionCode);
            }
            ps.setString(i++, "%" + escapeLike(keyword) + "%");
            ps.setString(i++, category);
            ps.setString(i, category);
            List<Headline> items = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(new Headline(rs.getString(1), rs.getDate(2).toLocalDate(),
                            rs.getString(3), rs.getString(4), rs.getString(5)));
                }
            }
            return items;
        }
    }

    /**
     * DB에 있는 분야 목록을 가나다순으로 돌려준다. 분야 필터 선택 상자에 쓴다.
     *
     * @return 분야 목록
     * @throws SQLException 조회하지 못한 경우
     */
    public List<String> findCategories() throws SQLException {
        try (Connection conn = db.open();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT DISTINCT category FROM headline ORDER BY category")) {
            List<String> categories = new ArrayList<>();
            while (rs.next()) {
                categories.add(rs.getString(1));
            }
            return categories;
        }
    }

    /**
     * headline 테이블을 비우고 헤드라인 목록을 파일에 적힌 순서(file_order)와 함께 다시 넣는다.
     * 트랜잭션은 부르는 쪽이 관리한다.
     *
     * @param conn      DB 연결
     * @param headlines 파일에 적힌 순서의 헤드라인 목록
     * @throws SQLException 저장하지 못한 경우
     */
    public static void replaceAll(Connection conn, List<Headline> headlines) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM headline");
        }
        try (PreparedStatement ps = conn.prepareStatement(INSERT)) {
            int order = 0;
            for (Headline h : headlines) {
                ps.setString(1, h.region());
                ps.setDate(2, Date.valueOf(h.date()));
                ps.setString(3, h.press());
                ps.setString(4, h.category());
                ps.setString(5, h.title());
                ps.setInt(6, order++);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /**
     * LIKE 검색어 안의 특수 문자(%, _, \)를 글자 그대로 찾도록 바꾼다.
     *
     * @param keyword 검색어
     * @return 바꾼 검색어
     */
    private static String escapeLike(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
