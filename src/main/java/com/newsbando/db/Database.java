package com.newsbando.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import com.newsbando.app.Resources;

/**
 * 이 컴퓨터에 설치된 MySQL에 JDBC로 연결한다.
 * 접속 정보는 src/main/resources/secret.properties(git 제외)의 db.url, db.user, db.password다.
 * 조회마다 연결을 새로 열어 스레드끼리 연결을 같이 쓰지 않는다.
 */
public final class Database {

    private static final String SECRET = "/secret.properties";
    private static final String SCHEMA = "/db/schema.sql";
    private static final String DATA = "/db/data.sql";
    /** 설치가 끝났는지 볼 때 쓰는 테이블 (data.sql이 마지막 트랜잭션 안에서 채운다) */
    private static final String INSTALL_MARK = "map_layer";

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
                        + "secret.properties로 복사해 MySQL 접속 정보를 적은 뒤 다시 빌드하세요.");
            }
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));   // 한글 값도 깨지지 않게 UTF-8로 읽는다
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
     * 테이블과 시드 데이터가 이미 들어 있는지 알려 준다.
     *
     * @param conn DB 연결
     * @return 설치가 끝났으면 true
     * @throws SQLException 확인하지 못한 경우
     */
    public static boolean isInstalled(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getTables(conn.getCatalog(), null, INSTALL_MARK, new String[] {"TABLE"})) {
            if (!rs.next()) {
                return false;
            }
        }
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + INSTALL_MARK)) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }

    /**
     * schema.sql로 테이블을 새로 만들고, data.sql의 시드 데이터를 한 트랜잭션으로 넣는다.
     * 넣다가 실패하면 데이터를 되돌리므로 다음 실행 때 다시 설치한다.
     *
     * @param conn DB 연결
     * @throws IOException  SQL 파일을 읽지 못한 경우
     * @throws SQLException 문장을 실행하지 못한 경우
     */
    public static void install(Connection conn) throws IOException, SQLException {
        runScript(conn, SCHEMA);   // MySQL의 CREATE·DROP은 바로 커밋되므로 트랜잭션 밖에서 실행한다
        conn.setAutoCommit(false);
        try {
            runScript(conn, DATA);
            conn.commit();
        } catch (SQLException e) {
            try {
                conn.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        }
        conn.setAutoCommit(true);
    }

    /**
     * SQL 파일의 문장을 차례로 실행한다. 문장은 줄 끝의 세미콜론으로 나누고, "--"로 시작하는 줄은 주석으로 건너뛴다.
     *
     * @param conn DB 연결
     * @param path 클래스패스의 SQL 파일 경로
     * @throws IOException  파일을 읽지 못한 경우
     * @throws SQLException 문장을 실행하지 못한 경우
     */
    private static void runScript(Connection conn, String path) throws IOException, SQLException {
        try (Statement st = conn.createStatement()) {
            for (String sql : stripComments(Resources.text(path)).split(";\\s*\\n")) {
                if (!sql.isBlank()) {
                    st.execute(sql);
                }
            }
        }
    }

    /**
     * SQL에서 "--"로 시작하는 주석 줄을 지운다.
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
