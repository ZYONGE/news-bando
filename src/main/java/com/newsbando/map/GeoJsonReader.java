package com.newsbando.map;

import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 지도 GeoJSON(FeatureCollection)을 읽어 지역 도형 목록으로 바꾼다.
 * 경도·위도는 메르카토르로 투영한다. 지도 좌표의 y는 아래쪽이 커지도록(화면과 같은 방향) 부호를 뒤집는다.
 */
public final class GeoJsonReader {

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private GeoJsonReader() {
    }

    /**
     * GeoJSON 파일 하나를 읽는다. Polygon과 MultiPolygon만 그리고, 도형이 없는 Feature는 건너뛴다.
     *
     * @param reader GeoJSON 파일
     * @return 지역 목록 (파일에 적힌 순서)
     * @throws IOException 읽지 못했거나 GeoJSON 형식이 아닌 경우
     */
    public static List<MapRegion> read(Reader reader) throws IOException {
        JsonObject root;
        try {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("GeoJSON 형식이 아닙니다", e);
        }
        List<MapRegion> regions = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("features")) {
            JsonObject feature = el.getAsJsonObject();
            JsonElement geometry = feature.get("geometry");
            if (geometry == null || geometry.isJsonNull()) {
                continue;
            }
            JsonObject p = feature.getAsJsonObject("properties");
            Path2D shape = toShape(geometry.getAsJsonObject());
            Point2D label = project(p.get("lx").getAsDouble(), p.get("ly").getAsDouble());
            regions.add(new MapRegion(text(p, "code"), text(p, "name"), text(p, "level"), text(p, "parentCode"),
                    shape, label, shape.getBounds2D()));
        }
        return regions;
    }

    /**
     * Polygon·MultiPolygon 도형을 Path2D로 바꾼다. 구멍과 섬은 짝홀 규칙(even-odd)으로 채우므로 고리 방향은 상관없다.
     *
     * @param geometry GeoJSON geometry
     * @return 지도 좌표의 도형
     * @throws IOException 지원하지 않는 도형 종류인 경우
     */
    private static Path2D toShape(JsonObject geometry) throws IOException {
        String type = geometry.get("type").getAsString();
        JsonArray coords = geometry.getAsJsonArray("coordinates");
        Path2D.Double path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        switch (type) {
            case "Polygon" -> addPolygon(path, coords);
            case "MultiPolygon" -> {
                for (JsonElement polygon : coords) {
                    addPolygon(path, polygon.getAsJsonArray());
                }
            }
            default -> throw new IOException("지원하지 않는 도형: " + type);
        }
        return path;
    }

    /**
     * 다각형 하나(바깥 고리 + 구멍 고리들)를 도형에 더한다.
     *
     * @param path    더할 도형
     * @param polygon 고리 목록 ([[경도, 위도], ...]의 목록)
     */
    private static void addPolygon(Path2D path, JsonArray polygon) {
        for (JsonElement ring : polygon) {
            boolean first = true;
            for (JsonElement pos : ring.getAsJsonArray()) {
                JsonArray lonLat = pos.getAsJsonArray();
                Point2D pt = project(lonLat.get(0).getAsDouble(), lonLat.get(1).getAsDouble());
                if (first) {
                    path.moveTo(pt.getX(), pt.getY());
                    first = false;
                } else {
                    path.lineTo(pt.getX(), pt.getY());
                }
            }
            path.closePath();
        }
    }

    /**
     * 경도·위도를 메르카토르 지도 좌표로 바꾼다. (x: 경도 라디안, y: 북쪽이 작아지는 메르카토르 값)
     *
     * @param lon 경도 (도)
     * @param lat 위도 (도)
     * @return 지도 좌표
     */
    static Point2D project(double lon, double lat) {
        double phi = Math.toRadians(lat);
        return new Point2D.Double(Math.toRadians(lon), -Math.log(Math.tan(Math.PI / 4 + phi / 2)));
    }

    /**
     * properties의 문자열 값을 꺼낸다.
     *
     * @param props GeoJSON properties
     * @param key   이름
     * @return 값, 없거나 null이면 null
     */
    private static String text(JsonObject props, String key) {
        JsonElement v = props.get(key);
        return v == null || v.isJsonNull() ? null : v.getAsString();
    }
}
