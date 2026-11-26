package com.newsbando.db;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import com.newsbando.app.Resources;

/**
 * 프로그램 안에 들어 있는 H2 DB(파일 DB)에 연결한다. 따로 설치할 DB 서버나 접속 정보가 필요 없다.
 * DB 파일은 사용자 홈의 .newsbando 폴더에 생긴다 (newsbando.mv.db). 지워도 다음 실행 때 다시 만든다.
 * 조회마다 연결을 새로 열어 스레드끼리 연결을 같이 쓰지 않는다.
 */
public final class Database {

    /** DB 파일이 생기는 폴더 */
    public static final Path FOLDER = Path.of(System.getProperty("user.home"), ".newsbando");

    private static final String SCHEMA = "/db/schema.sql";
    /** 식별자를 소문자로(MySQL과 같은 모양), 마지막 연결을 닫아도 프로그램이 끝날 때까지 DB를 열어 둠(연결이 빨라짐) */
    private static final String OPTIONS = ";DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

    private final String url;

    /**
     * JDBC 주소로 객체를 만든다. 연결은 {@link #open()}을 부를 때 연다.
     *
     * @param url JDBC 주소 (예: jdbc:h2:file:/Users/me/.newsbando/newsbando;DATABASE_TO_LOWER=TRUE)
     */
    public Database(String url) {
        this.url = url;
    }

    /**
     * 사용자 홈의 .newsbando 폴더에 있는 내장 DB를 쓰는 객체를 만든다.
     *
     * @return 내장 DB
     */
    public static Database embedded() {
        String file = FOLDER.resolve("newsbando").toAbsolutePath().toString().replace('\\', '/');
        return new Database("jdbc:h2:file:" + file + OPTIONS);
    }

    /**
     * 새 DB 연결을 연다. 처음이면 DB 파일을 만든다.
     *
     * @return DB 연결 (다 쓰면 닫는다)
     * @throws SQLException 연결하지 못한 경우 (예: 뉴스반도가 이미 실행 중이라 DB 파일이 잠김)
     */
    public Connection open() throws SQLException {
        return DriverManager.getConnection(url, "sa", "");
    }

    /**
     * schema.sql의 문장을 차례로 실행해 테이블을 만든다. 이미 있는 테이블은 그대로 둔다.
     *
     * @param conn DB 연결
     * @throws IOException  schema.sql을 읽지 못한 경우
     * @throws SQLException 문장을 실행하지 못한 경우
     */
    public static void createSchema(Connection conn) throws IOException, SQLException {
        try (Statement st = conn.createStatement()) {
            for (String sql : stripComments(Resources.text(SCHEMA)).split(";")) {
                if (!sql.isBlank()) {
                    st.execute(sql);
                }
            }
        }
    }

    /**
     * SQL에서 "--"로 시작하는 주석 줄을 지운다. 주석 안의 ";"로 문장이 잘리지 않도록 나누기 전에 부른다.
     *
     * @param sql SQL 파일 내용
     * @return 주석을 지운 내용
     */
    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder();
        for (String line : sql.split("\n")) {
            if (!line.strip().startsWith("--")) {
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }
}
