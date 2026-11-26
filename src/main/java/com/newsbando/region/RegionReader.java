package com.newsbando.region;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 지역 목록 파일(regions.csv)을 읽는다.
 * 열: code, name, level, parent_code, parent_name, short_parent, is_duplicate_name (지역 이름에는 쉼표가 없다)
 */
public final class RegionReader {

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private RegionReader() {
    }

    /**
     * regions.csv를 읽어 적힌 순서대로 지역 목록을 돌려준다. 첫 줄(열 이름)과 빈 줄은 건너뛴다.
     *
     * @param reader regions.csv (UTF-8)
     * @return 지역 목록
     * @throws IOException 파일을 읽지 못했거나 열 수가 모자란 줄이 있는 경우
     */
    public static List<Region> read(BufferedReader reader) throws IOException {
        List<Region> regions = new ArrayList<>();
        reader.readLine();   // 열 이름 줄
        String line;
        int lineNo = 1;
        while ((line = reader.readLine()) != null) {
            lineNo++;
            if (line.isBlank()) {
                continue;
            }
            String[] cols = line.split(",", -1);
            if (cols.length < 4) {
                throw new IOException("regions.csv " + lineNo + "번째 줄: 열이 모자랍니다");
            }
            String parent = cols[3].strip();
            regions.add(new Region(cols[0].strip(), cols[1].strip(), cols[2].strip(), parent.isEmpty() ? null : parent));
        }
        return regions;
    }
}
