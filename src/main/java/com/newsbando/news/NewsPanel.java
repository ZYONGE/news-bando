package com.newsbando.news;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.sql.SQLException;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import com.newsbando.region.RegionDirectory;

/**
 * 오른쪽 뉴스 패널: 지금 범위(지역)의 헤드라인 목록과 제목 검색·분야 필터.
 * 조회는 {@link NewsSearchWorker}가 백그라운드에서 하고, 늦게 끝난 이전 조회 결과는 버린다.
 */
public class NewsPanel extends JPanel {

    /** 목록에 보여 줄 최대 개수 (전체 지역은 2,000건이 넘어 최신 것만 보여 준다) */
    private static final int MAX_SHOWN = 300;
    /** 검색어를 치다가 이만큼 멈추면 조회한다 */
    private static final int SEARCH_DELAY_MS = 300;
    private static final String ALL_CATEGORIES = "전체 분야";
    private static final Color MUTED = new Color(0x7a7266);

    private final NewsDao dao;
    private final RegionDirectory regions;

    private final JLabel titleLabel = new JLabel();
    private final JLabel pathLabel = new JLabel();
    private final JTextField searchField = new JTextField();
    private final JComboBox<String> categoryBox = new JComboBox<>();
    private final JLabel countLabel = new JLabel(" ");
    private final DefaultListModel<Headline> model = new DefaultListModel<>();
    private final JList<Headline> list = new JList<>(model) {
        /**
         * 목록 너비를 늘 스크롤 영역 너비에 맞춘다 (긴 제목이 가로로 넘치지 않고 줄을 바꾸게).
         *
         * @return 항상 true
         */
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };
    private final JScrollPane listScroll = new JScrollPane(list, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final Timer searchTimer;

    private String regionCode;     // 지금 범위의 지역 코드, null이면 전체 지역
    private int requestId;         // 가장 최근 조회 번호 (늦게 끝난 이전 조회를 버릴 때 씀)

    /**
     * 뉴스 패널을 만든다. 범위는 {@link #setScope}로 정한다.
     *
     * @param dao        헤드라인 DB 조회 객체
     * @param regions    지역 코드 → 이름 찾아보기
     * @param categories 분야 목록 (분야 필터 선택 상자)
     */
    public NewsPanel(NewsDao dao, RegionDirectory regions, List<String> categories) {
        super(new BorderLayout());
        this.dao = dao;
        this.regions = regions;
        setPreferredSize(new Dimension(380, 600));
        setMinimumSize(new Dimension(300, 200));

        searchTimer = new Timer(SEARCH_DELAY_MS, e -> reload());
        searchTimer.setRepeats(false);

        add(createHeader(categories), BorderLayout.NORTH);
        add(createList(), BorderLayout.CENTER);
    }

    /**
     * 위쪽 머리 부분(범위 이름, 경로, 검색창, 분야 선택, 개수)을 만든다.
     *
     * @param categories 분야 목록
     * @return 머리 패널
     */
    private JPanel createHeader(List<String> categories) {
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 18f));
        pathLabel.setForeground(MUTED);
        countLabel.setForeground(MUTED);

        searchField.putClientProperty("JTextField.placeholderText", "제목 검색");
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.getAccessibleContext().setAccessibleName("헤드라인 제목 검색");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            /**
             * 글자를 넣으면 잠시 뒤 다시 조회한다.
             *
             * @param e 문서 변경 이벤트
             */
            @Override
            public void insertUpdate(DocumentEvent e) {
                searchTimer.restart();
            }

            /**
             * 글자를 지우면 잠시 뒤 다시 조회한다.
             *
             * @param e 문서 변경 이벤트
             */
            @Override
            public void removeUpdate(DocumentEvent e) {
                searchTimer.restart();
            }

            /**
             * 글자 속성이 바뀌면(일반 텍스트 필드에서는 거의 없음) 잠시 뒤 다시 조회한다.
             *
             * @param e 문서 변경 이벤트
             */
            @Override
            public void changedUpdate(DocumentEvent e) {
                searchTimer.restart();
            }
        });
        searchField.addActionListener(e -> {
            searchTimer.stop();
            reload();
        });

        categoryBox.addItem(ALL_CATEGORIES);
        categories.forEach(categoryBox::addItem);
        categoryBox.getAccessibleContext().setAccessibleName("분야");
        categoryBox.addActionListener(e -> reload());

        JPanel filters = new JPanel(new BorderLayout(8, 0));
        filters.add(searchField, BorderLayout.CENTER);
        filters.add(categoryBox, BorderLayout.EAST);

        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));
        for (Component c : new Component[] {titleLabel, Box.createVerticalStrut(4), pathLabel,
                Box.createVerticalStrut(12), filters, Box.createVerticalStrut(8), countLabel}) {
            ((JComponent) c).setAlignmentX(LEFT_ALIGNMENT);
            header.add(c);
        }
        filters.setMaximumSize(new Dimension(Integer.MAX_VALUE, filters.getPreferredSize().height));
        return header;
    }

    /**
     * 헤드라인 목록(스크롤)을 만든다. 패널 너비가 바뀌면 줄바꿈에 맞춰 칸 높이를 다시 잰다.
     *
     * @return 스크롤 패널
     */
    private JScrollPane createList() {
        list.setCellRenderer(new HeadlineRenderer());
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName("헤드라인 목록");
        listScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")));
        listScroll.getVerticalScrollBar().setUnitIncrement(16);
        listScroll.addComponentListener(new ComponentAdapter() {
            /**
             * 목록 너비가 바뀌면 칸 높이를 다시 재게 한다.
             *
             * @param e 크기 변경 이벤트
             */
            @Override
            public void componentResized(ComponentEvent e) {
                list.setFixedCellHeight(10);    // 칸 높이 캐시를 비우는 Swing 관용 방법
                list.setFixedCellHeight(-1);
            }
        });
        return listScroll;
    }

    /**
     * 뉴스 범위를 바꾸고 다시 조회한다. 검색어와 분야 선택은 그대로 둔다.
     *
     * @param code  지역 코드 (하위 지역 포함), null이면 전체 지역
     * @param title 범위 이름 (예: "경기도")
     * @param path  범위 설명 (예: "경기도 › 수원시")
     */
    public void setScope(String code, String title, String path) {
        regionCode = code;
        titleLabel.setText(title);
        pathLabel.setText(path);
        reload();
    }

    /**
     * 지금 범위·검색어·분야로 헤드라인을 다시 조회한다 (백그라운드 스레드).
     */
    private void reload() {
        int id = ++requestId;
        countLabel.setText("헤드라인을 불러오는 중…");
        new NewsSearchWorker(dao, regionCode, searchField.getText().strip(), selectedCategory(),
                items -> {
                    if (id == requestId) {
                        showItems(items);
                    }
                },
                error -> {
                    if (id == requestId) {
                        showError(error);
                    }
                }).execute();
    }

    /**
     * 분야 선택 상자에서 고른 분야를 돌려준다.
     *
     * @return 분야, "전체 분야"를 골랐으면 빈 문자열
     */
    private String selectedCategory() {
        if (categoryBox.getSelectedIndex() <= 0) {
            return "";
        }
        return (String) categoryBox.getSelectedItem();
    }

    /**
     * 조회 결과를 목록에 넣고 개수를 적는다. 너무 많으면 최신 MAX_SHOWN건만 넣는다.
     *
     * @param items 최신순 헤드라인 목록
     */
    private void showItems(List<Headline> items) {
        boolean tooMany = items.size() > MAX_SHOWN;
        model.clear();
        model.addAll(tooMany ? items.subList(0, MAX_SHOWN) : items);
        if (items.isEmpty()) {
            countLabel.setText("조건에 맞는 헤드라인이 없습니다.");
        } else if (tooMany) {
            countLabel.setText("헤드라인 " + items.size() + "건 · 최신 " + MAX_SHOWN + "건만 표시 (지역을 고르거나 검색하세요)");
        } else {
            countLabel.setText("헤드라인 " + items.size() + "건");
        }
        // 칸 높이를 다시 잰 뒤에 맨 위로 올린다 (바로 올리면 예전 높이로 계산돼 중간에 멈출 수 있음)
        SwingUtilities.invokeLater(() -> listScroll.getVerticalScrollBar().setValue(0));
    }

    /**
     * 조회에 실패한 이유를 개수 자리에 적고 목록을 비운다.
     *
     * @param error 실패 이유
     */
    private void showError(Exception error) {
        model.clear();
        String why = error instanceof SQLException ? "DB 조회 오류: " + error.getMessage() : error.toString();
        countLabel.setText("<html>헤드라인을 불러오지 못했습니다.<br>" + escape(why) + "</html>");
    }

    /**
     * HTML에 넣을 문자열의 특수 문자를 바꾼다.
     *
     * @param s 문자열
     * @return HTML에 안전한 문자열
     */
    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * 헤드라인 한 칸: 제목(줄바꿈) + "지역 · 언론사 · 날짜 · 분야".
     * 제목은 HTML 라벨 대신 줄바꿈하는 글 상자로 그려, 목록을 채울 때 칸마다 HTML을 해석하는 부하가 없다.
     */
    private final class HeadlineRenderer extends JPanel implements ListCellRenderer<Headline> {

        private static final int SIDE_PADDING = 16;

        private final JTextArea title = new JTextArea();
        private final JLabel meta = new JLabel();

        /**
         * 칸 모양을 만든다.
         */
        HeadlineRenderer() {
            super(new BorderLayout(0, 4));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xe5e0d4)),
                    BorderFactory.createEmptyBorder(10, SIDE_PADDING, 10, SIDE_PADDING)));
            title.setFont(meta.getFont().deriveFont(14f));
            title.setLineWrap(true);
            title.setWrapStyleWord(true);
            title.setEditable(false);
            title.setOpaque(false);
            title.setBorder(null);
            meta.setFont(meta.getFont().deriveFont(12f));
            add(title, BorderLayout.CENTER);
            add(meta, BorderLayout.SOUTH);
        }

        /**
         * 헤드라인 하나를 칸에 채운다. 제목은 목록 너비에 맞춰 줄을 바꾼다.
         *
         * @param jList    목록
         * @param h        헤드라인
         * @param index    순번
         * @param selected 선택되었으면 true
         * @param focused  초점이 있으면 true
         * @return 칸 구성 요소
         */
        @Override
        public Component getListCellRendererComponent(JList<? extends Headline> jList, Headline h, int index,
                                                      boolean selected, boolean focused) {
            title.setText(h.title());
            // 글 상자에 너비를 주어야 줄바꿈한 높이(preferred size)가 정해진다
            title.setSize(Math.max(120, jList.getWidth() - SIDE_PADDING * 2), Short.MAX_VALUE);
            meta.setText(regions.label(h.region()) + " · " + h.press() + " · " + h.date() + " · " + h.category());
            if (selected) {
                setBackground(jList.getSelectionBackground());
                title.setForeground(jList.getSelectionForeground());
                meta.setForeground(jList.getSelectionForeground());
            } else {
                setBackground(jList.getBackground());
                title.setForeground(jList.getForeground());
                meta.setForeground(MUTED);
            }
            return this;
        }
    }
}
