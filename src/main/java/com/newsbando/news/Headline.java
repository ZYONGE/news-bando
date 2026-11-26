package com.newsbando.news;

import java.time.LocalDate;

/**
 * 헤드라인 한 개.
 *
 * @param region   지역 코드 (regions.csv의 code)
 * @param date     날짜
 * @param press    언론사 (가상)
 * @param category 분야
 * @param title    제목
 */
public record Headline(String region, LocalDate date, String press, String category, String title) {
}
