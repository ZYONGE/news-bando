package com.newsbando.news;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.newsbando.db.Database;

/**
 * DB에서 헤드라인과 분야 목록을 조회한다.
 */
public final class NewsDao {

    /** 두 조회가 같이 쓰는 열, 언론사·분야 연결, 검색어·분야 조건, 정렬 (날짜 최신순, 같은 날짜는 원본에 적힌 순서) */
    private static final String SELECT = """
            SELECT h.region_code, h.news_date, p.name, c.name, h.title
            FROM headline h
            JOIN press p ON p.id = h.press_id
            JOIN category c ON c.id = h.category_id
            """;
    private static final String FILTER_AND_ORDER = """
            WHERE h.title LIKE ? AND (? = '' OR c.name = ?)
            ORDER BY h.news_date DESC, h.id""";

    /** 지역과 그 하위 지역 전체의 헤드라인. 하위 지역 코드는 WITH RECURSIVE로 모은다. */
    private static final String IN_SCOPE = """
            WITH RECURSIVE scope (code) AS (
                SELECT code FROM region WHERE code = ?
                UNION ALL
                SELECT r.code FROM region r JOIN scope s ON r.parent_code = s.code
            )
            """ + SELECT + "JOIN scope s ON s.code = h.region_code\n" + FILTER_AND_ORDER;

    /** 전체 지역의 헤드라인 */
    private static final String ALL = SELECT + FILTER_AND_ORDER;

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
     * 지역(과 하위 지역 전체)의 헤드라인을 날짜 최신순(같은 날짜는 원본에 적힌 순서)으로 찾는다.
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
     * 분야 목록을 가나다순으로 돌려준다. 분야 필터 선택 상자에 쓴다.
     *
     * @param conn DB 연결
     * @return 분야 목록
     * @throws SQLException 조회하지 못한 경우
     */
    public static List<String> findCategories(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT name FROM category ORDER BY name")) {
            List<String> categories = new ArrayList<>();
            while (rs.next()) {
                categories.add(rs.getString(1));
            }
            return categories;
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
