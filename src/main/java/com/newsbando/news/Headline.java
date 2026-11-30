package com.newsbando.news;

import java.time.LocalDate;

/**
 * 화면에 보일 헤드라인 한 개.
 *
 * @param region   지역 코드
 * @param date     날짜
 * @param press    언론사 이름
 * @param category 분야 이름
 * @param title    제목
 */
public record Headline(String region, LocalDate date, String press, String category, String title) {
}
