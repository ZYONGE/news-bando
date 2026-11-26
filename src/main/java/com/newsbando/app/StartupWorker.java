package com.newsbando.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.SwingWorker;

import com.newsbando.db.Database;
import com.newsbando.db.SchemaReader;
import com.newsbando.map.GeoJsonReader;
import com.newsbando.map.MapLayers;
import com.newsbando.map.MapRegion;
import com.newsbando.news.Headline;
import com.newsbando.news.HeadlineReader;
import com.newsbando.news.NewsDao;
import com.newsbando.region.Region;
import com.newsbando.region.RegionDao;
import com.newsbando.region.RegionDirectory;
import com.newsbando.region.RegionReader;

/**
 * 프로그램을 시작할 때 오래 걸리는 준비를 백그라운드 스레드에서 한다.
 * regions.csv·headlines.txt 읽기 → DB 연결·테이블 만들기 → 지역·헤드라인 DB 저장 → 지도 GeoJSON 4단계 읽기 → ERD용 구조 읽기.
 * 진행률({@link #setProgress})과 지금 하는 일({@link #publish})을 불러오기 화면에 넘긴다.
 */
public class StartupWorker extends SwingWorker<StartupWorker.Result, String> {

    private static final String[] MAP_FILES = {"peninsula", "sido", "sigungu", "gu"};

    /**
     * 준비가 끝난 결과.
     *
     * @param db         DB 접속 정보
     * @param regions    지역 코드 → 이름 찾아보기
     * @param layers     단계별 지도 레이어
     * @param tables     ERD용 DB 테이블 구조
     * @param categories 분야 목록
     */
    public record Result(Database db, RegionDirectory regions, MapLayers layers,
                         List<SchemaReader.Table> tables, List<String> categories) {
    }

    private final Consumer<String> onStep;
    private final Consumer<Result> onSuccess;
    private final Consumer<Throwable> onError;

    /**
     * 진행 안내와 결과를 받을 곳을 정한다. 실행은 {@link #execute()}로 한다.
     *
     * @param onStep    지금 하는 일 안내를 받을 곳 (화면 스레드에서 불림)
     * @param onSuccess 결과를 받을 곳 (화면 스레드에서 불림)
     * @param onError   실패 이유를 받을 곳 (화면 스레드에서 불림)
     */
    public StartupWorker(Consumer<String> onStep, Consumer<Result> onSuccess, Consumer<Throwable> onError) {
        this.onStep = onStep;
        this.onSuccess = onSuccess;
        this.onError = onError;
    }

    /**
     * 백그라운드 스레드에서 준비를 차례로 한다.
     *
     * @return 준비 결과
     * @throws Exception 파일·DB 준비에 실패한 경우
     */
    @Override
    protected Result doInBackground() throws Exception {
        step(5, "지역 목록(regions.csv)을 읽는 중…");
        List<Region> regionList = readRegions();
        RegionDirectory regions = new RegionDirectory(regionList);

        step(10, "헤드라인 파일(headlines.txt)을 읽는 중…");
        List<Headline> headlines = readHeadlines(regions);

        step(20, "MySQL에 연결하는 중…");
        Database db = Database.fromSecretFile();
        try (Connection conn = db.open()) {
            step(30, "테이블을 준비하는 중…");
            Database.createSchema(conn);
            step(35, "지역 " + regionList.size() + "곳과 헤드라인 " + headlines.size() + "건을 DB에 넣는 중…");
            saveAll(conn, regionList, headlines);
        }

        MapLayers layers = readMapLayers();

        step(95, "DB 구조와 분야 목록을 읽는 중…");
        List<SchemaReader.Table> tables;
        try (Connection conn = db.open()) {
            tables = SchemaReader.read(conn);
        }
        List<String> categories = new NewsDao(db).findCategories();

        step(100, "준비 완료");
        return new Result(db, regions, layers, tables, categories);
    }

    /**
     * regions.csv를 읽는다.
     *
     * @return 파일에 적힌 지역 목록
     * @throws IOException 파일을 읽지 못한 경우
     */
    private static List<Region> readRegions() throws IOException {
        try (BufferedReader reader = Resources.reader("/data/regions.csv")) {
            return RegionReader.read(reader);
        }
    }

    /**
     * headlines.txt를 읽는다. 건너뛴 줄은 줄 번호와 이유를 콘솔(표준 오류)에 남긴다.
     *
     * @param regions 쓸 수 있는 지역 코드
     * @return 파일에 적힌 순서의 헤드라인 목록
     * @throws IOException 파일을 읽지 못한 경우
     */
    private static List<Headline> readHeadlines(RegionDirectory regions) throws IOException {
        List<String> warnings = new ArrayList<>();
        List<Headline> headlines;
        try (BufferedReader reader = Resources.reader("/data/news/headlines.txt")) {
            headlines = HeadlineReader.read(reader, regions.codes(), warnings);
        }
        warnings.forEach(w -> System.err.println("headlines.txt " + w));
        System.err.println("headlines.txt: 헤드라인 " + headlines.size() + "건, 건너뛴 줄 " + warnings.size() + "개");
        return headlines;
    }

    /**
     * 지도 GeoJSON 4단계(한반도, 시·도, 시·군·구, 일반구)를 차례로 읽는다. 파일마다 진행률을 10씩 올린다.
     *
     * @return 단계별 지도 레이어
     * @throws IOException 파일을 읽지 못한 경우
     */
    private MapLayers readMapLayers() throws IOException {
        List<List<MapRegion>> layers = new ArrayList<>();
        for (int i = 0; i < MAP_FILES.length; i++) {
            step(50 + i * 10, "지도 데이터를 읽는 중… (" + (i + 1) + "/" + MAP_FILES.length + ", " + MAP_FILES[i] + ")");
            try (BufferedReader reader = Resources.reader("/data/map/" + MAP_FILES[i] + ".geojson")) {
                layers.add(GeoJsonReader.read(reader));
            }
        }
        return new MapLayers(layers.get(0), layers.get(1), layers.get(2), layers.get(3));
    }

    /**
     * 지역(upsert)과 헤드라인(비우고 다시 넣기)을 한 트랜잭션으로 저장한다. 실패하면 모두 되돌린다.
     * 되돌리기도 실패하면(연결이 끊긴 경우 등) 그 오류는 원래 오류에 덧붙여, 화면에는 원래 실패 이유가 보이게 한다.
     * 실패한 연결은 호출한 쪽에서 바로 닫으므로 자동 커밋은 성공했을 때만 되돌린다.
     *
     * @param conn      DB 연결
     * @param regions   지역 목록
     * @param headlines 헤드라인 목록
     * @throws SQLException 저장하지 못한 경우
     */
    private static void saveAll(Connection conn, List<Region> regions, List<Headline> headlines) throws SQLException {
        conn.setAutoCommit(false);
        try {
            RegionDao.upsertAll(conn, regions);
            NewsDao.replaceAll(conn, headlines);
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
     * 진행률과 지금 하는 일을 화면에 알린다.
     *
     * @param progress 진행률 0~100
     * @param message  안내 문구
     */
    private void step(int progress, String message) {
        setProgress(progress);
        publish(message);
    }

    /**
     * publish로 모인 안내 문구 중 마지막 것을 화면에 넘긴다 (화면 스레드).
     *
     * @param messages 안내 문구 목록
     */
    @Override
    protected void process(List<String> messages) {
        onStep.accept(messages.get(messages.size() - 1));
    }

    /**
     * 준비가 끝나면 화면 스레드에서 결과(또는 실패 이유)를 넘긴다.
     * 결과로 화면을 만들다 오류가 나도 실패로 알려, 불러오기 화면에 이유와 "다시 시도" 버튼이 나오게 한다.
     */
    @Override
    protected void done() {
        Result result;
        try {
            result = get();
        } catch (ExecutionException e) {
            onError.accept(e.getCause());
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            onError.accept(e);
            return;
        }
        try {
            onSuccess.accept(result);
        } catch (RuntimeException e) {
            e.printStackTrace();
            onError.accept(e);
        }
    }
}
