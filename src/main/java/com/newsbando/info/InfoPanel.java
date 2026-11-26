package com.newsbando.info;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.io.IOException;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;

import com.newsbando.app.Resources;
import com.newsbando.db.SchemaReader.Table;

/**
 * 정보 탭: 왼쪽 목록에서 고른 항목(데이터 출처, 기술 스택, API·라이브러리, ERD)을 오른쪽에 보여 준다.
 * 글은 resources/info/*.html에 있고, ERD는 실제 DB 구조로 그린다.
 */
public class InfoPanel extends JPanel {

    /** 항목 이름과 글 파일 (파일이 null이면 ERD) */
    private static final String[][] SECTIONS = {
        {"데이터 출처", "/info/sources.html"},
        {"기술 스택", "/info/tech.html"},
        {"API · 라이브러리", "/info/apis.html"},
        {"ERD", null},
    };

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);

    /**
     * 정보 탭을 만든다.
     *
     * @param tables ERD로 그릴 DB 테이블 구조
     */
    public InfoPanel(List<Table> tables) {
        super(new BorderLayout());
        String[] names = new String[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) {
            names[i] = SECTIONS[i][0];
            JComponent page = SECTIONS[i][1] == null ? new ErdPanel(tables) : htmlPage(SECTIONS[i][1]);
            content.add(pageScroll(page), names[i]);
        }

        JScrollPane menuScroll = new JScrollPane(createMenu(names));
        menuScroll.setPreferredSize(new Dimension(180, 0));
        menuScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UIManager.getColor("Component.borderColor")));
        add(menuScroll, BorderLayout.WEST);
        add(content, BorderLayout.CENTER);
    }

    /**
     * 왼쪽 항목 목록을 만든다. 항목을 고르면 오른쪽에 그 화면을 보여 준다.
     *
     * @param names 항목 이름들
     * @return 첫 항목이 골라진 목록
     */
    private JList<String> createMenu(String[] names) {
        JList<String> menu = new JList<>(names);
        menu.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        menu.setFixedCellHeight(36);
        menu.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        menu.getAccessibleContext().setAccessibleName("정보 항목");
        menu.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && menu.getSelectedValue() != null) {
                cards.show(content, menu.getSelectedValue());
            }
        });
        menu.setSelectedIndex(0);
        return menu;
    }

    /**
     * 오른쪽에 보일 화면을 테두리 없는 스크롤 영역에 넣는다.
     *
     * @param page 항목 화면
     * @return 스크롤 영역
     */
    private static JScrollPane pageScroll(JComponent page) {
        JScrollPane scroll = new JScrollPane(page);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    /**
     * HTML 글 파일을 읽기 전용 화면으로 만든다. 화면 글꼴(한글)을 그대로 쓰도록 설정한다.
     *
     * @param path 클래스패스의 HTML 파일
     * @return 글 화면
     */
    private static JEditorPane htmlPage(String path) {
        JEditorPane pane = new JEditorPane();
        pane.setContentType("text/html");
        pane.setEditable(false);
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        pane.setFont(UIManager.getFont("Label.font").deriveFont(14f));
        pane.setBorder(BorderFactory.createEmptyBorder(16, 24, 24, 24));
        try {
            pane.setText(Resources.text(path));
        } catch (IOException e) {
            pane.setText("<p>" + path + " 파일을 읽지 못했습니다.</p>");
        }
        pane.setCaretPosition(0);
        return pane;
    }
}
