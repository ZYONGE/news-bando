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
 * 정보 탭의 ERD를 그리려고 실제 DB의 모든 테이블 구조(열, 기본 키, 외래 키, 행 수)를 JDBC 메타데이터로 읽는다.
 */
public final class SchemaReader {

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
     * 지금 DB(MySQL 데이터베이스)에 있는 모든 테이블의 구조와 행 수를 이름순으로 읽는다.
     *
     * @param conn DB 연결
     * @return 테이블 목록
     * @throws SQLException 읽지 못한 경우
     */
    public static List<Table> read(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        String catalog = conn.getCatalog();   // MySQL은 데이터베이스 이름이 catalog다
        List<Table> tables = new ArrayList<>();
        for (String table : tableNames(meta, catalog)) {
            tables.add(new Table(table, columns(meta, catalog, table), rowCount(conn, table)));
        }
        return tables;
    }

    /**
     * 데이터베이스의 테이블 이름을 이름순으로 읽는다.
     *
     * @param meta    DB 메타데이터
     * @param catalog 데이터베이스 이름
     * @return 테이블 이름 목록
     * @throws SQLException 읽지 못한 경우
     */
    private static List<String> tableNames(DatabaseMetaData meta, String catalog) throws SQLException {
        List<String> names = new ArrayList<>();
        try (ResultSet rs = meta.getTables(catalog, null, "%", new String[] {"TABLE"})) {
            while (rs.next()) {
                names.add(rs.getString("TABLE_NAME"));
            }
        }
        names.sort(null);
        return names;
    }

    /**
     * 테이블의 열 목록을 정의된 순서대로 읽는다. 기본 키·외래 키 정보도 함께 붙인다.
     *
     * @param meta   DB 메타데이터
     * @param catalog 데이터베이스 이름
     * @param table  테이블 이름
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
                String type = typeName(rs.getString("TYPE_NAME"), rs.getInt("COLUMN_SIZE"), rs.getInt("DECIMAL_DIGITS"));
                columns.add(new Column(name, type, pk.contains(name), fk.get(name),
                        rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable));
            }
        }
        return columns;
    }

    /**
     * DB가 알려 준 자료형 이름을 ERD에 적을 짧은 이름으로 바꾼다. (예: "VARCHAR", 10 → "VARCHAR(10)")
     *
     * @param type   DB의 자료형 이름
     * @param size   문자열 열의 최대 길이, DECIMAL 열의 전체 자릿수
     * @param digits DECIMAL 열의 소수 자릿수
     * @return ERD에 적을 자료형
     */
    private static String typeName(String type, int size, int digits) {
        return switch (type) {
            case "VARCHAR" -> "VARCHAR(" + size + ")";
            case "DECIMAL" -> "DECIMAL(" + size + "," + digits + ")";
            case "BIT" -> "BOOLEAN";   // MySQL의 BOOLEAN은 TINYINT(1)이고, JDBC는 BIT로 알려 준다
            default -> type;
        };
    }

    /**
     * 테이블의 기본 키 열 이름을 읽는다.
     *
     * @param meta   DB 메타데이터
     * @param catalog 데이터베이스 이름
     * @param table  테이블 이름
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
     * @param meta   DB 메타데이터
     * @param catalog 데이터베이스 이름
     * @param table  테이블 이름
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
     * @param table 테이블 이름 (DB 메타데이터에서 읽은 이름)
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
