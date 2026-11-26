package com.newsbando.app;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * JAR 안(클래스패스)의 데이터 파일을 연다.
 */
public final class Resources {

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private Resources() {
    }

    /**
     * 클래스패스의 텍스트 파일을 UTF-8로 연다. 파일 맨 앞의 BOM(메모장 등이 붙임)은 건너뛴다.
     *
     * @param path 클래스패스 경로 (예: "/data/regions.csv")
     * @return 파일 리더 (다 쓰면 닫는다)
     * @throws IOException 파일이 없거나 읽지 못한 경우
     */
    public static BufferedReader reader(String path) throws IOException {
        InputStream in = Resources.class.getResourceAsStream(path);
        if (in == null) {
            throw new FileNotFoundException(path + " 파일이 없습니다");
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        reader.mark(1);
        if (reader.read() != '﻿') {
            reader.reset();
        }
        return reader;
    }

    /**
     * 클래스패스의 텍스트 파일 전체를 문자열로 읽는다.
     *
     * @param path 클래스패스 경로
     * @return 파일 내용
     * @throws IOException 파일이 없거나 읽지 못한 경우
     */
    public static String text(String path) throws IOException {
        try (BufferedReader reader = reader(path)) {
            StringBuilder out = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                out.append(buf, 0, n);
            }
            return out.toString();
        }
    }
}
