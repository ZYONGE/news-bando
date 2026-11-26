package com.newsbando.app;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

import com.newsbando.info.InfoPanel;
import com.newsbando.map.MapPanel;
import com.newsbando.map.MapRegion;
import com.newsbando.map.MapView;
import com.newsbando.news.NewsDao;
import com.newsbando.news.NewsPanel;
import com.newsbando.region.RegionDirectory;

/**
 * 뉴스반도 창. 시작할 때는 불러오기 화면을 보이고, 준비가 끝나면 탭 두 개(지도, 정보)를 보인다.
 * 지도 패널의 이벤트(단계 변경, 지역 선택, 배율 변경)를 받아 위쪽 현재 위치와 뉴스 패널의 범위를 바꾼다.
 */
public class MainFrame extends JFrame {

    private static final String CARD_LOADING = "loading";
    private static final String CARD_MAIN = "main";
    private static final Color MUTED = new Color(0x7a7266);
    private static final String CREDIT = "<html><b>샘플 데이터</b> · 언론사에 “(가상)”이 붙은 헤드라인은 지어낸 문장이고, "
            + "나머지는 표시된 언론사의 실제 기사 제목입니다.<br>"
            + "지도: 통계청 SGIS 행정동 경계(공공누리 제1유형)를 가공한 vuski/admdongkor (CC BY 4.0) · "
            + "북한 경계: Made with Natural Earth.</html>";

    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final LoadingPanel loading = new LoadingPanel(this::startLoading);

    private final JButton backButton = new JButton("← 뒤로");
    private final JLabel breadcrumb = new JLabel();
    private final JLabel levelBadge = new JLabel();
    private MapPanel mapPanel;
    private NewsPanel newsPanel;
    private RegionDirectory regions;

    /**
     * 창을 만들고 불러오기를 시작한다.
     */
    public MainFrame() {
        super("뉴스반도");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 680));
        setSize(1320, 860);
        setLocationRelativeTo(null);

        body.add(loading, CARD_LOADING);
        JLabel credit = new JLabel(CREDIT);
        credit.setFont(credit.getFont().deriveFont(11f));
        credit.setForeground(MUTED);
        credit.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(6, 16, 6, 16)));
        add(body, BorderLayout.CENTER);
        add(credit, BorderLayout.SOUTH);
        bindEscape();
        startLoading();
    }

    /**
     * 불러오기 화면을 보이고 {@link StartupWorker}(백그라운드 스레드)로 준비를 시작한다.
     */
    private void startLoading() {
        loading.reset();
        cards.show(body, CARD_LOADING);
        StartupWorker worker = new StartupWorker(loading::showStep, this::showMain, loading::showError);
        worker.addPropertyChangeListener(e -> {
            if ("progress".equals(e.getPropertyName())) {
                loading.setProgress((Integer) e.getNewValue());
            }
        });
        worker.execute();
    }

    /**
     * 준비가 끝나면 지도·뉴스 화면과 정보 탭을 만들어 보인다.
     *
     * @param result 준비 결과
     */
    private void showMain(StartupWorker.Result result) {
        regions = result.regions();
        mapPanel = new MapPanel(result.layers());
        newsPanel = new NewsPanel(new NewsDao(result.db()), regions, result.categories());

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mapPanel, newsPanel);
        split.setResizeWeight(1);   // 창을 키우면 지도가 넓어진다
        split.setBorder(BorderFactory.createEmptyBorder());

        JPanel mapTab = new JPanel(new BorderLayout());
        mapTab.add(createTopBar(), BorderLayout.NORTH);
        mapTab.add(split, BorderLayout.CENTER);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("지도", mapTab);
        tabs.addTab("정보", new InfoPanel(result.tables()));
        tabs.setMnemonicAt(0, KeyEvent.VK_1);
        tabs.setMnemonicAt(1, KeyEvent.VK_2);
        body.add(tabs, CARD_MAIN);
        cards.show(body, CARD_MAIN);

        mapPanel.addPropertyChangeListener(MapPanel.PROP_VIEW, e -> onViewChanged());
        mapPanel.addPropertyChangeListener(MapPanel.PROP_SELECTED, e -> updateNewsScope());
        mapPanel.addPropertyChangeListener(MapPanel.PROP_SCALE, e -> updateLevelBadge());
        onViewChanged();
        mapPanel.requestFocusInWindow();
    }

    /**
     * 지도 탭 위쪽 줄(뒤로 버튼, 현재 위치, 단계·배율)을 만든다.
     *
     * @return 위쪽 줄 패널
     */
    private JPanel createTopBar() {
        backButton.addActionListener(e -> mapPanel.goBack());
        backButton.setToolTipText("한 단계 위로 (Esc)");
        breadcrumb.setFont(breadcrumb.getFont().deriveFont(Font.BOLD, 14f));
        levelBadge.setForeground(MUTED);

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.add(backButton);
        left.add(breadcrumb);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(8, 4, 8, 16)));
        bar.add(left, BorderLayout.WEST);
        bar.add(levelBadge, BorderLayout.EAST);
        return bar;
    }

    /**
     * 단계가 바뀌면 현재 위치, 뒤로 버튼, 단계 표시, 뉴스 범위를 바꾼다.
     */
    private void onViewChanged() {
        MapView view = mapPanel.getView();
        breadcrumb.setText(String.join("  ›  ", view.path()));
        backButton.setEnabled(view.level() > 0);
        updateLevelBadge();
        updateNewsScope();
    }

    /**
     * 오른쪽 위에 "N단계 · 단계 이름 · 배율"을 적는다.
     */
    private void updateLevelBadge() {
        MapView view = mapPanel.getView();
        levelBadge.setText(String.format("%d단계 · %s · 배율 %.2f", view.level(), view.levelName(), mapPanel.getScaleRatio()));
    }

    /**
     * 뉴스 범위를 정한다. 고른 지역이 있으면 그 지역, 없으면 들어간 지역(하위 지역 포함), 0·1단계는 전체 지역.
     */
    private void updateNewsScope() {
        MapRegion selected = mapPanel.getSelected();
        MapRegion entered = mapPanel.getView().entered();
        if (selected != null) {
            newsPanel.setScope(selected.code(), selected.name(), regions.path(selected.code()));
        } else if (entered != null) {
            newsPanel.setScope(entered.code(), entered.name(), regions.path(entered.code()) + " 전체");
        } else {
            newsPanel.setScope(null, "전체 지역", "모든 지역의 최신 헤드라인 · 지도에서 지역을 고르면 좁혀집니다");
        }
    }

    /**
     * Esc를 창 전체 단축키로 연결한다: 한 단계 위로.
     */
    private void bindEscape() {
        JComponent root = getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "back");
        root.getActionMap().put("back", new AbstractAction() {
            /**
             * Esc를 누르면 지도를 한 단계 위로 올린다.
             *
             * @param e 동작 이벤트
             */
            @Override
            public void actionPerformed(ActionEvent e) {
                if (mapPanel != null) {
                    mapPanel.goBack();
                }
            }
        });
    }
}
