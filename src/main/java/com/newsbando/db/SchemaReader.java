package com.newsbando.db;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 정보 탭의 ERD를 그리려고 실제 DB의 테이블 구조(열, 기본 키, 외래 키, 행 수)를 JDBC 메타데이터로 읽는다.
 */
public final class SchemaReader {

    /** ERD에 그릴 테이블 (그리는 순서) */
    private static final List<String> TABLES = List.of("region", "headline");

    /**
     * 열 하나.
     *
     * @param name       열 이름
     * @param type       자료형 (예: "VARCHAR(10)")
     * @param primaryKey 기본 키이면 true
     * @param foreignKey 외래 키가 가리키는 "테이블.열", 아니면 null
     * @param nullable   NULL을 허용하면 true
     */
    public record Column(String name, String type, boolean primaryKey, String foreignKey, boolean nullable) {
    }

    /**
     * 테이블 하나.
     *
     * @param name     테이블 이름
     * @param columns  열 목록 (정의된 순서)
     * @param rowCount 행 수
     */
    public record Table(String name, List<Column> columns, long rowCount) {
    }

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private SchemaReader() {
    }

    /**
     * region, headline 테이블의 구조와 행 수를 읽는다.
     *
     * @param conn DB 연결
     * @return 테이블 목록
     * @throws SQLException 읽지 못한 경우
     */
    public static List<Table> read(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        String catalog = conn.getCatalog();
        List<Table> tables = new ArrayList<>();
        for (String table : TABLES) {
            tables.add(new Table(table, columns(meta, catalog, table), rowCount(conn, table)));
        }
        return tables;
    }

    /**
     * 테이블의 열 목록을 정의된 순서대로 읽는다. 기본 키·외래 키 정보도 함께 붙인다.
     *
     * @param meta    DB 메타데이터
     * @param catalog DB 이름
     * @param table   테이블 이름
     * @return 열 목록
     * @throws SQLException 읽지 못한 경우
     */
    private static List<Column> columns(DatabaseMetaData meta, String catalog, String table) throws SQLException {
        Set<String> pk = primaryKeys(meta, catalog, table);
        Map<String, String> fk = foreignKeys(meta, catalog, table);
        List<Column> columns = new ArrayList<>();
        try (ResultSet rs = meta.getColumns(catalog, null, table, null)) {
            while (rs.next()) {
                String name = rs.getString("COLUMN_NAME");
                String type = rs.getString("TYPE_NAME");
                if (type.startsWith("VARCHAR")) {
                    type += "(" + rs.getInt("COLUMN_SIZE") + ")";
                }
                columns.add(new Column(name, type, pk.contains(name), fk.get(name),
                        rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable));
            }
        }
        return columns;
    }

    /**
     * 테이블의 기본 키 열 이름을 읽는다.
     *
     * @param meta    DB 메타데이터
     * @param catalog DB 이름
     * @param table   테이블 이름
     * @return 기본 키 열 이름 집합
     * @throws SQLException 읽지 못한 경우
     */
    private static Set<String> primaryKeys(DatabaseMetaData meta, String catalog, String table) throws SQLException {
        Set<String> keys = new HashSet<>();
        try (ResultSet rs = meta.getPrimaryKeys(catalog, null, table)) {
            while (rs.next()) {
                keys.add(rs.getString("COLUMN_NAME"));
            }
        }
        return keys;
    }

    /**
     * 테이블의 외래 키를 읽는다.
     *
     * @param meta    DB 메타데이터
     * @param catalog DB 이름
     * @param table   테이블 이름
     * @return 열 이름 → 가리키는 "테이블.열"
     * @throws SQLException 읽지 못한 경우
     */
    private static Map<String, String> foreignKeys(DatabaseMetaData meta, String catalog, String table)
            throws SQLException {
        Map<String, String> keys = new HashMap<>();
        try (ResultSet rs = meta.getImportedKeys(catalog, null, table)) {
            while (rs.next()) {
                keys.put(rs.getString("FKCOLUMN_NAME"), rs.getString("PKTABLE_NAME") + "." + rs.getString("PKCOLUMN_NAME"));
            }
        }
        return keys;
    }

    /**
     * 테이블의 행 수를 센다.
     *
     * @param conn  DB 연결
     * @param table 테이블 이름 (코드 안의 고정 목록에서만 온다)
     * @return 행 수
     * @throws SQLException 세지 못한 경우
     */
    private static long rowCount(Connection conn, String table) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
