package com.newsbando.info;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JPanel;

import com.newsbando.db.SchemaReader.Column;
import com.newsbando.db.SchemaReader.Table;

/**
 * 실제 DB에서 읽은 테이블 구조로 ERD(개체-관계 다이어그램)를 그린다.
 * 테이블은 {@link #COLUMNS}의 열에 위에서부터 쌓고, 외래 키는 까마귀발 표기(1 : N)로 잇는다.
 * 관계선은 열 사이 빈칸에서만 꺾이고, 같은 빈칸을 지나는 선은 한 칸씩 옆으로 비켜 겹치지 않는다. 자기 참조 외래 키는 왼쪽에 고리로 그린다.
 */
public class ErdPanel extends JPanel {

    /**
     * 테이블을 놓을 열 (왼쪽부터). 외래 키가 가리키는 테이블을 왼쪽 열에 두어, 관계선이 바로 옆 열 사이로만 지나게 한다.
     * 여기에 없는 테이블은 맨 오른쪽 열에 놓는다.
     */
    private static final List<List<String>> COLUMNS = List.of(
            List.of("region_level", "data_source", "press_type"),
            List.of("region", "map_layer", "press", "category", "llm_model"),
            List.of("headline", "keyword", "region_summary"),
            List.of("headline_source", "headline_keyword", "summary_headline"));

    private static final int MARGIN = 70;
    private static final int GAP = 140;         // 열 사이 빈칸 (관계선이 지나는 곳)
    private static final int V_GAP = 36;        // 같은 열의 테이블 사이 간격
    private static final int LANE_START = 18;   // 빈칸 왼쪽에서 첫 관계선까지 거리
    private static final int LANE_STEP = 10;    // 같은 빈칸을 지나는 관계선 사이 간격
    private static final int LOOP_OUT = 24;     // 자기 참조 고리가 상자 왼쪽으로 나가는 거리
    private static final int HEADER_H = 34;
    private static final int ROW_H = 26;
    private static final int MIN_BOX_W = 220;
    private static final Color HEADER_BG = new Color(0x6b6355);
    private static final Color BOX_BORDER = new Color(0x6b6355);
    private static final Color ROW_LINE = new Color(0xe5e0d4);
    private static final Color PK = new Color(0xd9822b);
    private static final Color FK = new Color(0x3b7bbf);
    private static final Color MUTED = new Color(0x7a7266);
    private static final Color LINE = new Color(0x2b2620);

    private final List<Table> tables;
    private final Map<String, Rectangle> boxes = new LinkedHashMap<>();

    /**
     * 그릴 테이블 목록으로 패널을 만든다.
     *
     * @param tables DB에서 읽은 테이블 목록
     */
    public ErdPanel(List<Table> tables) {
        this.tables = tables;
        setBackground(Color.WHITE);
        getAccessibleContext().setAccessibleName("DB ERD 그림");
    }

    /**
     * 테이블 상자 크기에 맞춘 패널 크기를 돌려준다.
     *
     * @return 패널 크기
     */
    @Override
    public Dimension getPreferredSize() {
        layoutBoxes(getFontMetrics(erdFont()));
        int w = MARGIN;
        int h = 0;
        for (Rectangle r : boxes.values()) {
            w = Math.max(w, r.x + r.width + MARGIN);
            h = Math.max(h, r.y + r.height);
        }
        return new Dimension(w, h + 120);
    }

    /**
     * ERD 글씨에 쓰는 글꼴(패널 글꼴의 13pt)을 돌려준다.
     *
     * @return ERD 글꼴
     */
    private Font erdFont() {
        return getFont().deriveFont(13f);
    }

    /**
     * 테이블마다 상자 자리를 정한다. 열마다 위에서부터 쌓고, 한 열의 상자 너비는 그 열에서 가장 긴 열 설명에 맞춘다.
     *
     * @param fm 글씨 크기를 잴 FontMetrics
     */
    private void layoutBoxes(FontMetrics fm) {
        boxes.clear();
        int x = MARGIN;
        for (List<Table> column : tableColumns()) {
            int w = MIN_BOX_W;
            for (Table t : column) {
                w = Math.max(w, boxWidth(t, fm));
            }
            int y = MARGIN;
            for (Table t : column) {
                Rectangle box = new Rectangle(x, y, w, HEADER_H + ROW_H * t.columns().size());
                boxes.put(t.name(), box);
                y += box.height + V_GAP;
            }
            x += w + GAP;
        }
    }

    /**
     * 테이블을 {@link #COLUMNS}에 따라 열로 나눈다. DB에는 없는 이름은 건너뛰고, 목록에 없는 테이블은 마지막 열에 모은다.
     *
     * @return 열 목록 (각 열은 위에서부터의 테이블 목록)
     */
    private List<List<Table>> tableColumns() {
        List<List<Table>> columns = new ArrayList<>();
        Set<String> placed = new HashSet<>();
        for (List<String> names : COLUMNS) {
            List<Table> column = new ArrayList<>();
            for (String name : names) {
                Table t = findTable(name);
                if (t != null) {
                    column.add(t);
                    placed.add(name);
                }
            }
            columns.add(column);
        }
        List<Table> rest = tables.stream().filter(t -> !placed.contains(t.name())).toList();
        if (!rest.isEmpty()) {
            columns.add(rest);
        }
        return columns;
    }

    /**
     * 테이블 상자에 필요한 너비를 잰다 (키 표시 + 열 설명 + 자료형).
     *
     * @param t  테이블
     * @param fm 글씨 크기를 잴 FontMetrics
     * @return 너비 (px)
     */
    private static int boxWidth(Table t, FontMetrics fm) {
        int w = 0;
        for (Column c : t.columns()) {
            w = Math.max(w, 48 + fm.stringWidth(columnLabel(c)) + 24 + fm.stringWidth(c.type()) + 12);
        }
        return w;
    }

    /**
     * 테이블 상자와 관계선, 설명을 그린다.
     *
     * @param g 그래픽 컨텍스트
     */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(erdFont());
            layoutBoxes(g2.getFontMetrics());
            for (Table t : tables) {
                paintTable(g2, t, boxes.get(t.name()));
            }
            paintRelations(g2);
            paintCaption(g2);
        } finally {
            g2.dispose();
        }
    }

    /**
     * 테이블 상자 하나를 그린다: 머리(이름·행 수) + 열마다 한 줄(PK/FK 표시, 이름, 자료형).
     *
     * @param g2  그래픽 컨텍스트
     * @param t   테이블
     * @param box 상자 자리
     */
    private void paintTable(Graphics2D g2, Table t, Rectangle box) {
        FontMetrics fm = g2.getFontMetrics();
        Stroke thin = g2.getStroke();
        g2.setColor(Color.WHITE);
        g2.fill(box);
        g2.setColor(HEADER_BG);
        g2.fillRect(box.x, box.y, box.width, HEADER_H);
        g2.setColor(Color.WHITE);
        Font plain = g2.getFont();
        Font badgeFont = plain.deriveFont(Font.BOLD, 12f);
        g2.setFont(plain.deriveFont(Font.BOLD, 14f));
        g2.drawString(t.name(), box.x + 12, box.y + 22);
        g2.setFont(plain);
        String rows = String.format("%,d행", t.rowCount());
        g2.drawString(rows, box.x + box.width - 12 - fm.stringWidth(rows), box.y + 22);

        int y = box.y + HEADER_H;
        for (Column c : t.columns()) {
            g2.setColor(ROW_LINE);
            g2.drawLine(box.x, y, box.x + box.width, y);
            g2.setColor(c.primaryKey() ? PK : FK);
            g2.setFont(badgeFont);
            g2.drawString(keyBadge(c), box.x + 12, y + 18);
            g2.setFont(plain);
            g2.setColor(LINE);
            g2.drawString(columnLabel(c), box.x + 48, y + 18);
            g2.setColor(MUTED);
            g2.drawString(c.type(), box.x + box.width - 12 - fm.stringWidth(c.type()), y + 18);
            y += ROW_H;
        }
        g2.setColor(BOX_BORDER);
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(box);
        g2.setStroke(thin);   // 다음 테이블의 줄 구분선이 굵어지지 않게 되돌린다
    }

    /**
     * 외래 키마다 관계선을 그린다. 외래 키 쪽(N)에 까마귀발, 가리키는 쪽(1)에 세로 막대 두 개를 그린다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintRelations(Graphics2D g2) {
        g2.setColor(LINE);
        g2.setStroke(new BasicStroke(1.5f));
        Map<Integer, Integer> lanesUsed = new HashMap<>();   // 빈칸 왼쪽 x → 그 빈칸을 지나는 관계선 수
        for (Table t : tables) {
            Rectangle from = boxes.get(t.name());
            for (int i = 0; i < t.columns().size(); i++) {
                Column c = t.columns().get(i);
                if (c.foreignKey() == null) {
                    continue;
                }
                String[] target = c.foreignKey().split("\\.");
                Table toTable = findTable(target[0]);
                if (toTable == null) {
                    continue;
                }
                Rectangle to = boxes.get(toTable.name());
                int fromY = rowCenter(from, i);
                int toY = rowCenter(to, columnIndex(toTable, target[1]));
                if (from == to) {
                    paintSelfLoop(g2, from.x, fromY, toY);
                } else {
                    int gapLeft = from.x < to.x ? from.x + from.width : to.x + to.width;
                    int lane = lanesUsed.merge(gapLeft, 1, Integer::sum) - 1;
                    paintLink(g2, from, fromY, to, toY, gapLeft + LANE_START + lane * LANE_STEP);
                }
            }
        }
    }

    /**
     * 자기 참조 관계(예: region.parent_code → region.code)를 상자 왼쪽 고리로 그린다.
     *
     * @param g2    그래픽 컨텍스트
     * @param x     상자 왼쪽 x
     * @param manyY 외래 키 열의 y (N 쪽)
     * @param oneY  가리키는 열의 y (1 쪽)
     */
    private void paintSelfLoop(Graphics2D g2, int x, int manyY, int oneY) {
        int out = x - LOOP_OUT;
        Path2D path = new Path2D.Double();
        path.moveTo(x, manyY);
        path.lineTo(out, manyY);
        path.lineTo(out, oneY);
        path.lineTo(x, oneY);
        g2.draw(path);
        paintMany(g2, x, manyY, -1);
        paintOne(g2, x, oneY, -1);
        g2.drawString("N", x - 16, manyY - 6);
        g2.drawString("1", x - 14, oneY - 6);
    }

    /**
     * 서로 다른 두 테이블 사이의 관계를 꺾인 선으로 그린다. 세로 부분은 열 사이 빈칸의 laneX에 둔다.
     *
     * @param g2    그래픽 컨텍스트
     * @param from  외래 키가 있는 상자 (N 쪽)
     * @param fromY 외래 키 열의 y
     * @param to    가리키는 상자 (1 쪽)
     * @param toY   가리키는 열의 y
     * @param laneX 선의 세로 부분이 지나는 x
     */
    private void paintLink(Graphics2D g2, Rectangle from, int fromY, Rectangle to, int toY, int laneX) {
        boolean toLeft = to.x < from.x;
        int startX = toLeft ? from.x : from.x + from.width;
        int endX = toLeft ? to.x + to.width : to.x;
        Path2D path = new Path2D.Double();
        path.moveTo(startX, fromY);
        path.lineTo(laneX, fromY);
        path.lineTo(laneX, toY);
        path.lineTo(endX, toY);
        g2.draw(path);
        int dirFrom = toLeft ? -1 : 1;
        paintMany(g2, startX, fromY, dirFrom);
        paintOne(g2, endX, toY, -dirFrom);
        g2.drawString("N", startX + dirFrom * 20 - 4, fromY - 8);
        g2.drawString("1", endX - dirFrom * 20 - 3, toY - 8);
    }

    /**
     * 까마귀발(N 쪽) 표시를 그린다.
     *
     * @param g2  그래픽 컨텍스트
     * @param x   상자 테두리 x
     * @param y   선의 y
     * @param dir 선이 나가는 방향 (1 오른쪽, -1 왼쪽)
     */
    private static void paintMany(Graphics2D g2, int x, int y, int dir) {
        int tip = x + dir * 14;
        g2.drawLine(tip, y, x, y - 7);
        g2.drawLine(tip, y, x, y + 7);
        g2.drawLine(tip + dir * 4, y - 7, tip + dir * 4, y + 7);
    }

    /**
     * "하나만" 표시(세로 막대 두 개)를 그린다.
     *
     * @param g2  그래픽 컨텍스트
     * @param x   상자 테두리 x
     * @param y   선의 y
     * @param dir 선이 나가는 방향 (1 오른쪽, -1 왼쪽)
     */
    private static void paintOne(Graphics2D g2, int x, int y, int dir) {
        g2.drawLine(x + dir * 8, y - 7, x + dir * 8, y + 7);
        g2.drawLine(x + dir * 13, y - 7, x + dir * 13, y + 7);
    }

    /**
     * ERD 아래에 설명을 적는다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintCaption(Graphics2D g2) {
        int bottom = boxes.values().stream().mapToInt(r -> r.y + r.height).max().orElse(MARGIN);
        g2.setColor(MUTED);
        g2.drawString("실행 중인 MySQL에서 JDBC DatabaseMetaData로 읽어 그린 ERD입니다 (테이블 " + tables.size()
                + "개, 행 수는 지금 값).", MARGIN, bottom + 44);
        g2.drawString("까마귀발 쪽이 N, 막대 두 개 쪽이 1 · headline_keyword·summary_headline은 N : M을 잇는 연결 테이블 · "
                + "llm_model·region_summary는 지역 한 문장 요약(추후 구현)용", MARGIN, bottom + 68);
    }

    /**
     * 상자에 적을 열 이름을 만든다. NULL을 허용하는 열은 표시를 붙인다.
     *
     * @param c 열
     * @return 열 이름 (예: "parent_code (NULL 허용)")
     */
    private static String columnLabel(Column c) {
        return c.name() + (c.nullable() ? " (NULL 허용)" : "");
    }

    /**
     * 열 앞에 붙일 키 표시를 정한다.
     *
     * @param c 열
     * @return 기본 키면 "PK", 외래 키면 "FK", 둘 다 아니면 빈 문자열
     */
    private static String keyBadge(Column c) {
        if (c.primaryKey()) {
            return "PK";
        }
        if (c.foreignKey() != null) {
            return "FK";
        }
        return "";
    }

    /**
     * 이름으로 테이블을 찾는다.
     *
     * @param name 테이블 이름
     * @return 테이블, 없으면 null
     */
    private Table findTable(String name) {
        for (Table t : tables) {
            if (t.name().equals(name)) {
                return t;
            }
        }
        return null;
    }

    /**
     * 상자 안 열 한 줄의 가운데 y를 돌려준다.
     *
     * @param box   테이블 상자
     * @param index 열 순번
     * @return y 좌표
     */
    private static int rowCenter(Rectangle box, int index) {
        return box.y + HEADER_H + ROW_H * index + ROW_H / 2;
    }

    /**
     * 열 이름의 순번을 찾는다.
     *
     * @param t    테이블
     * @param name 열 이름
     * @return 순번, 없으면 0
     */
    private static int columnIndex(Table t, String name) {
        for (int i = 0; i < t.columns().size(); i++) {
            if (t.columns().get(i).name().equals(name)) {
                return i;
            }
        }
        return 0;
    }
}
