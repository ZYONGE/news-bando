package com.newsbando.news;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * GET /api/news?region={code}: 지역의 헤드라인 목록을 최신순 JSON으로 돌려준다.
 * 서버가 시작될 때 headlines.txt를 한 번 읽어 메모리에 둔다. (DB가 생기면 MySQL에서 읽도록 바꾼다)
 */
@WebServlet(urlPatterns = "/api/news", loadOnStartup = 1)
public class NewsServlet extends HttpServlet {

    private static final String HEADLINES = "/data/news/headlines.txt";
    private static final String REGIONS = "/data/regions.csv";

    /** 지역 코드 → 최신순 헤드라인 목록 */
    private Map<String, List<Headline>> byRegion = Map.of();

    /**
     * 지역 코드 목록과 헤드라인 파일을 읽어, 지역별 최신순(같은 날짜는 파일에 적힌 순서) 목록으로 둔다.
     * 건너뛴 줄은 Tomcat 로그에 남긴다.
     *
     * @throws ServletException 파일을 읽지 못한 경우
     */
    @Override
    public void init() throws ServletException {
        Set<String> codes;
        try {
            codes = readRegionCodes();
        } catch (IOException e) {
            throw new ServletException("지역 코드 파일(regions.csv)을 읽지 못했습니다", e);
        }
        try {
            List<String> warnings = new ArrayList<>();
            List<Headline> headlines;
            try (BufferedReader reader = open(HEADLINES)) {
                headlines = HeadlineReader.read(reader, codes, warnings);
            }
            warnings.forEach(w -> log("headlines.txt " + w));
            byRegion = headlines.stream()
                    .sorted(Comparator.comparing(Headline::date).reversed())
                    .collect(Collectors.groupingBy(Headline::region));
            log("headlines.txt: 헤드라인 " + headlines.size() + "개, 지역 " + byRegion.size() + "곳, 건너뛴 줄 " + warnings.size() + "개");
        } catch (IOException e) {
            throw new ServletException("헤드라인 파일을 읽지 못했습니다", e);
        }
    }

    /**
     * region 파라미터의 헤드라인 목록을 JSON으로 응답한다. 헤드라인이 없는 지역은 빈 목록이다.
     * 코드 앞뒤의 공백은 무시한다.
     * 응답 예: {"region":"41111","items":[{"date":"2026-11-20","press":"반도일보(가상)","category":"문화","title":"..."}]}
     *
     * @param request  요청
     * @param response 응답
     * @throws IOException 응답을 쓰지 못한 경우
     */
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json; charset=UTF-8");
        String region = request.getParameter("region");
        region = region == null ? "" : region.strip();
        if (region.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write("{\"error\":" + quote("region 파라미터가 필요합니다") + "}");
            return;
        }
        response.getWriter().write(toJson(region, byRegion.getOrDefault(region, List.of())));
    }

    /**
     * regions.csv의 code 열(첫 칸)을 읽는다.
     *
     * @return 지역 코드 집합
     * @throws IOException 파일을 읽지 못한 경우
     */
    private Set<String> readRegionCodes() throws IOException {
        Set<String> codes = new HashSet<>();
        try (BufferedReader reader = open(REGIONS)) {
            reader.readLine();   // 열 이름 줄
            String line;
            while ((line = reader.readLine()) != null) {
                String code = line.split(",", 2)[0].strip();
                if (!code.isEmpty()) {
                    codes.add(code);
                }
            }
        }
        return codes;
    }

    /**
     * 클래스패스(WEB-INF/classes)의 파일을 UTF-8로 연다. 파일 맨 앞의 BOM(메모장 등이 붙임)은 건너뛴다.
     *
     * @param path 클래스패스 경로 (예: "/data/regions.csv")
     * @return 파일 리더
     * @throws IOException 파일이 없거나 읽지 못한 경우
     */
    private BufferedReader open(String path) throws IOException {
        InputStream in = NewsServlet.class.getResourceAsStream(path);
        if (in == null) {
            throw new FileNotFoundException(path);
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        reader.mark(1);
        if (reader.read() != '﻿') {
            reader.reset();
        }
        return reader;
    }

    /**
     * 지역 코드와 헤드라인 목록을 JSON 문자열로 만든다.
     *
     * @param region 지역 코드
     * @param items  헤드라인 목록
     * @return JSON 문자열
     */
    private static String toJson(String region, List<Headline> items) {
        StringBuilder json = new StringBuilder("{\"region\":").append(quote(region)).append(",\"items\":[");
        for (int i = 0; i < items.size(); i++) {
            Headline h = items.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"date\":").append(quote(h.date().toString()))
                    .append(",\"press\":").append(quote(h.press()))
                    .append(",\"category\":").append(quote(h.category()))
                    .append(",\"title\":").append(quote(h.title()))
                    .append('}');
        }
        return json.append("]}").toString();
    }

    /**
     * 문자열을 JSON 문자열 값(큰따옴표 포함)으로 바꾼다. 따옴표, 역슬래시, 제어 문자를 이스케이프한다.
     *
     * @param s 원래 문자열
     * @return JSON 문자열 값
     */
    private static String quote(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') {
                out.append('\\').append(c);
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }
}
