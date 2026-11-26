package com.newsbando.db;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import com.newsbando.app.Resources;

/**
 * MySQL 접속 정보를 들고 있다가 필요할 때 연결을 연다.
 * 접속 정보는 src/main/resources/secret.properties(git 제외)의 db.url, db.user, db.password다.
 * 조회마다 연결을 새로 열어 스레드끼리 연결을 같이 쓰지 않는다.
 */
public final class Database {

    private static final String SECRET = "/secret.properties";
    private static final String SCHEMA = "/db/schema.sql";

    private final String url;
    private final String user;
    private final String password;

    /**
     * 접속 정보로 객체를 만든다. 연결은 {@link #open()}을 부를 때 연다.
     *
     * @param url      JDBC 주소 (예: jdbc:mysql://localhost:3306/newsbando?createDatabaseIfNotExist=true)
     * @param user     사용자 이름
     * @param password 비밀번호
     */
    public Database(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    /**
     * secret.properties를 읽어 객체를 만든다.
     *
     * @return 접속 정보를 담은 객체
     * @throws IOException 파일이 없거나 필요한 값이 빠진 경우
     */
    public static Database fromSecretFile() throws IOException {
        Properties props = new Properties();
        try (InputStream in = Database.class.getResourceAsStream(SECRET)) {
            if (in == null) {
                throw new IOException("secret.properties가 없습니다. src/main/resources/secret.properties.example을 "
                        + "secret.properties로 복사해 DB 접속 정보를 적은 뒤 다시 빌드하세요.");
            }
            props.load(in);
        }
        String url = props.getProperty("db.url");
        String user = props.getProperty("db.user");
        if (url == null || user == null) {
            throw new IOException("secret.properties에 db.url과 db.user가 필요합니다.");
        }
        return new Database(url.strip(), user.strip(), props.getProperty("db.password", ""));
    }

    /**
     * 새 DB 연결을 연다.
     *
     * @return DB 연결 (다 쓰면 닫는다)
     * @throws SQLException 연결하지 못한 경우 (MySQL이 꺼져 있거나 접속 정보가 틀림)
     */
    public Connection open() throws SQLException {
        return DriverManager.getConnection(url, user, password);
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
