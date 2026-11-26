package com.newsbando.news;

import java.io.BufferedReader;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 지역별로 나눈 헤드라인 txt 파일(headlines.txt)을 읽는다.
 * <ul>
 *   <li>"#"으로 시작하는 줄은 주석, 빈 줄은 무시한다.</li>
 *   <li>"[코드 이름]" 줄은 지역 구역의 시작이다. 이름은 사람이 읽기 위한 것이라 코드만 본다.</li>
 *   <li>구역 안의 줄은 "날짜 | 언론사 | 분야 | 제목"이다.</li>
 *   <li>"[미분류]" 구역은 LLM 분류 스크립트가 처리할 헤드라인이라 건너뛴다.</li>
 * </ul>
 */
public final class HeadlineReader {

    /** 분류 전 헤드라인을 모아 두는 구역 이름 */
    public static final String UNCLASSIFIED = "미분류";

    /** 칸마다 최대 글자 수 (schema.sql의 headline 열 길이와 같게 맞춘다) */
    private static final int MAX_PRESS = 60;
    private static final int MAX_CATEGORY = 20;
    private static final int MAX_TITLE = 300;

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private HeadlineReader() {
    }

    /**
     * 헤드라인 파일을 읽어 적힌 순서대로 헤드라인 목록을 돌려준다.
     * 잘못된 줄은 건너뛰고, 줄 번호와 이유를 warnings에 추가한다.
     *
     * @param reader      헤드라인 파일 (UTF-8)
     * @param regionCodes 쓸 수 있는 지역 코드
     * @param warnings    건너뛴 줄의 설명이 추가되는 목록
     * @return 헤드라인 목록 ([미분류] 구역 제외)
     * @throws IOException 파일을 읽지 못한 경우
     */
    public static List<Headline> read(BufferedReader reader, Set<String> regionCodes, List<String> warnings)
            throws IOException {
        List<Headline> headlines = new ArrayList<>();
        String region = null;          // 지금 구역의 지역 코드, 구역 밖이면 null
        boolean unclassified = false;  // [미분류] 구역이면 그 안의 줄을 조용히 건너뜀
        boolean unknownRegion = false; // 없는 지역 코드 구역이면 그 안의 줄을 경고와 함께 건너뜀
        int lineNo = 0;
        String line;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            if (lineNo == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);   // 메모장 등이 붙이는 BOM 제거
            }
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                region = sectionCode(line);
                unclassified = region.equals(UNCLASSIFIED);
                unknownRegion = !unclassified && !regionCodes.contains(region);
                if (unknownRegion) {
                    warnings.add(lineNo + "번째 줄: 없는 지역 코드 \"" + region + "\" (이 구역을 건너뜀)");
                }
                continue;
            }
            if (unclassified) {
                continue;
            }
            if (unknownRegion) {
                warnings.add(lineNo + "번째 줄: 없는 지역 코드 \"" + region + "\" 구역 안의 줄");
                continue;
            }
            if (region == null) {
                warnings.add(lineNo + "번째 줄: 지역 구역([코드 이름]) 밖에 있는 줄");
                continue;
            }
            Headline headline = parseLine(region, line);
            if (headline == null) {
                warnings.add(lineNo + "번째 줄: \"날짜 | 언론사 | 분야 | 제목\" 형식이 아님 (날짜는 YYYY-MM-DD)");
            } else if (tooLong(headline)) {
                warnings.add(lineNo + "번째 줄: 너무 김 (언론사 " + MAX_PRESS + "자, 분야 " + MAX_CATEGORY
                        + "자, 제목 " + MAX_TITLE + "자까지)");
            } else {
                headlines.add(headline);
            }
        }
        return headlines;
    }

    /**
     * DB 열 길이(schema.sql)보다 긴 칸이 있는지 알려 준다. 긴 줄이 하나라도 DB에 들어가면 저장 전체가 실패하므로 미리 거른다.
     *
     * @param h 헤드라인
     * @return 너무 긴 칸이 있으면 true
     */
    private static boolean tooLong(Headline h) {
        return h.press().length() > MAX_PRESS || h.category().length() > MAX_CATEGORY || h.title().length() > MAX_TITLE;
    }

    /**
     * 구역 머리 줄에서 지역 코드(첫 단어)를 꺼낸다. 예: "[41110 수원시]" → "41110", "[미분류]" → "미분류"
     *
     * @param line "["로 시작해 "]"로 끝나는 줄
     * @return 지역 코드
     */
    private static String sectionCode(String line) {
        String inside = line.substring(1, line.length() - 1).strip();
        return inside.split("\\s+", 2)[0];
    }

    /**
     * 헤드라인 한 줄을 읽는다. 제목 안의 "|"는 그대로 둔다.
     *
     * @param region 지역 코드
     * @param line   "날짜 | 언론사 | 분야 | 제목" 줄
     * @return 헤드라인, 형식이 틀리면 null
     */
    private static Headline parseLine(String region, String line) {
        String[] parts = line.split("\\|", 4);
        if (parts.length < 4) {
            return null;
        }
        String press = parts[1].strip();
        String category = parts[2].strip();
        String title = parts[3].strip();
        if (press.isEmpty() || category.isEmpty() || title.isEmpty()) {
            return null;
        }
        try {
            return new Headline(region, LocalDate.parse(parts[0].strip()), press, category, title);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
