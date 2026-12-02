package com.newsbando.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.swing.SwingWorker;

import com.newsbando.db.Database;
import com.newsbando.db.SchemaReader;
import com.newsbando.map.GeoJsonReader;
import com.newsbando.map.MapLayerDao;
import com.newsbando.map.MapLayers;
import com.newsbando.map.MapRegion;
import com.newsbando.map.Terrain;
import com.newsbando.news.NewsDao;
import com.newsbando.region.RegionDao;
import com.newsbando.region.RegionDirectory;

/**
 * 프로그램을 시작할 때 오래 걸리는 준비를 백그라운드 스레드에서 한다.
 * MySQL 연결 → (처음이면) 테이블·시드 데이터 설치 → 지역·분야·지도 레이어 목록 조회 → 지도 GeoJSON 4단계 읽기 → 3D 지형 고도 읽기 → ERD용 구조 읽기.
 * 진행률({@link #setProgress})과 지금 하는 일({@link #publish})을 불러오기 화면에 넘긴다.
 */
public class StartupWorker extends SwingWorker<StartupWorker.Result, String> {

    /**
     * 준비가 끝난 결과.
     *
     * @param db         DB 접속 정보
     * @param regions    지역 코드 → 이름 찾아보기
     * @param layers     단계별 지도 레이어
     * @param terrain    3D 지도의 지형 높이
     * @param tables     ERD용 DB 테이블 구조
     * @param categories 분야 목록
     */
    public record Result(Database db, RegionDirectory regions, MapLayers layers, Terrain terrain,
                         List<SchemaReader.Table> tables, List<String> categories) {
    }

    private static final Logger LOG = Logger.getLogger(StartupWorker.class.getName());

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
        step(5, "MySQL에 연결하는 중…");
        Database db = Database.fromSecretFile();
        try (Connection conn = db.open()) {
            if (!Database.isInstalled(conn)) {
                step(15, "처음 실행: 테이블을 만들고 시드 데이터를 넣는 중…");
                Database.install(conn);
            }
            step(30, "지역·분야 목록을 읽는 중…");
            RegionDirectory regions = new RegionDirectory(RegionDao.findAll(conn));
            List<String> categories = NewsDao.findCategories(conn);
            List<String> mapFiles = MapLayerDao.findFileNames(conn);

            MapLayers layers = readMapLayers(mapFiles);
            step(88, "지형 고도와 해안선을 만드는 중…");
            Terrain terrain = Terrain.load("/data/map/terrain.bin", layers);

            step(95, "DB 구조를 읽는 중…");
            List<SchemaReader.Table> tables = SchemaReader.read(conn);

            step(100, "준비 완료");
            return new Result(db, regions, layers, terrain, tables, categories);
        }
    }

    /**
     * 지도 GeoJSON 4단계(한반도, 시·도, 시·군·구, 일반구)를 차례로 읽는다. 파일마다 진행률을 올린다.
     *
     * @param files 0단계부터 차례로 GeoJSON 파일 이름 (DB map_layer)
     * @return 단계별 지도 레이어
     * @throws IOException 파일을 읽지 못했거나 4단계가 아닌 경우
     */
    private MapLayers readMapLayers(List<String> files) throws IOException {
        if (files.size() != 4) {
            throw new IOException("map_layer 테이블에 지도 단계가 4개 있어야 합니다 (지금 " + files.size() + "개)");
        }
        List<List<MapRegion>> layers = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            step(40 + i * 12, "지도 데이터를 읽는 중… (" + (i + 1) + "/4, " + files.get(i) + ")");
            try (BufferedReader reader = Resources.reader("/data/map/" + files.get(i))) {
                layers.add(GeoJsonReader.read(reader));
            }
        }
        return new MapLayers(layers.get(0), layers.get(1), layers.get(2), layers.get(3));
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
            LOG.log(Level.SEVERE, "시작 화면을 만들지 못했습니다", e);
            onError.accept(e);
        }
    }
}
