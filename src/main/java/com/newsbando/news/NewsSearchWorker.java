package com.newsbando.news;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.SwingWorker;

/**
 * 헤드라인 DB 조회를 백그라운드 스레드에서 하고, 끝나면 결과를 화면 스레드(EDT)에 넘긴다.
 * 조회하는 동안에도 지도·목록 화면은 멈추지 않는다.
 */
public class NewsSearchWorker extends SwingWorker<List<Headline>, Void> {

    private final NewsDao dao;
    private final String regionCode;
    private final String keyword;
    private final String category;
    private final Consumer<List<Headline>> onSuccess;
    private final Consumer<Exception> onError;

    /**
     * 조회 조건과 결과를 받을 곳을 정한다. 실행은 {@link #execute()}로 한다.
     *
     * @param dao        헤드라인 DB 조회 객체
     * @param regionCode 지역 코드 (하위 지역 포함), null이면 전체 지역
     * @param keyword    제목 검색어, 빈 문자열이면 거르지 않음
     * @param category   분야, 빈 문자열이면 거르지 않음
     * @param onSuccess  조회 결과를 받을 곳 (화면 스레드에서 불림)
     * @param onError    실패 이유를 받을 곳 (화면 스레드에서 불림)
     */
    public NewsSearchWorker(NewsDao dao, String regionCode, String keyword, String category,
                            Consumer<List<Headline>> onSuccess, Consumer<Exception> onError) {
        this.dao = dao;
        this.regionCode = regionCode;
        this.keyword = keyword;
        this.category = category;
        this.onSuccess = onSuccess;
        this.onError = onError;
    }

    /**
     * 백그라운드 스레드에서 DB를 조회한다.
     *
     * @return 헤드라인 목록
     * @throws Exception 조회하지 못한 경우
     */
    @Override
    protected List<Headline> doInBackground() throws Exception {
        return dao.find(regionCode, keyword, category);
    }

    /**
     * 조회가 끝나면 화면 스레드에서 결과(또는 실패 이유)를 넘긴다.
     */
    @Override
    protected void done() {
        try {
            onSuccess.accept(get());
        } catch (ExecutionException e) {
            onError.accept(e.getCause() instanceof Exception cause ? cause : e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            onError.accept(e);
        }
    }
}
