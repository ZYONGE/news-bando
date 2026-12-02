package com.newsbando.map;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.DisplayMode;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.Transparency;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.newsbando.region.RegionDirectory;

/**
 * 한반도 지도를 그리고 마우스·키보드로 단계를 오가게 하는 패널.
 * <ul>
 *   <li>단계: 0 한반도 → 1 시·도 → 2 시·군·구 → 3 특례시 일반구. 한 화면에는 한 단계의 레이어만 그린다.</li>
 *   <li>휠: 위로 확대, 아래로 축소 (Google Maps와 같음) / 드래그: 이동. 손을 떼면 배율과 위치로 단계를 정하고 그 지역이 가운데에 꽉 차게 맞춘다.</li>
 *   <li>클릭: 하위 지역이 있으면 들어가고, 없으면 그 지역을 고른다(뉴스 목록을 좁힌다).</li>
 *   <li>키보드: Tab·Shift+Tab으로 지역 고르기, Enter·스페이스로 클릭과 같은 동작.</li>
 *   <li>3D (D-028, D-030, D-034): 고정된 한반도 모형(해안에서 둥글게 솟는 바탕 + 동고서저의 큰 흐름을 30배로 과장, 매끈한 겉면)
 *       하나를 카메라로 본다.
 *       확대·축소·기울이기·돌리기는 같은 모형을 다른 거리·각도에서 보는 것뿐이다.
 *       오른쪽 아래 구체({@link TiltBall})를 위아래로 끌거나 Shift+위아래 화살표로 기울이고(0~60°), 좌우로 끌거나 Shift+좌우 화살표로 돌린다 (D-042).
 *       단계가 바뀌어도 기울기·방향은 그대로다.</li>
 * </ul>
 * 단계가 바뀌면 {@link #PROP_VIEW}, 지역을 고르면 {@link #PROP_SELECTED}, 배율이 바뀌면 {@link #PROP_SCALE}
 * 속성 변경 이벤트를 보낸다.
 */
public class MapPanel extends JPanel {

    /** 단계가 바뀔 때 보내는 속성 이름 (값: {@link MapView}) */
    public static final String PROP_VIEW = "view";
    /** 지역을 고를 때 보내는 속성 이름 (값: {@link MapRegion}, 고른 것을 지우면 null) */
    public static final String PROP_SELECTED = "selected";
    /** 확대·이동할 때 보내는 속성 이름 (값: 1단계 기준 배율 Double) */
    public static final String PROP_SCALE = "scale";

    private static final boolean SCROLL_DOWN_ZOOMS_IN = false;  // false: 위로 굴리면 확대 (Google Maps와 같음, D-028)
    private static final double ZOOM_IN_STEP = 1.3;             // 기준 배율의 1.3배 이상 키우면 한 단계 들어감
    private static final double ZOOM_OUT_STEP = 0.8;            // 기준 배율의 0.8배 이하로 줄이면 한 단계 나옴
    private static final double FIT_PADDING = 0.675;            // 지역을 화면에 맞출 때 차지하는 비율 (D-036: 예전 0.9의 75%)
    private static final double WHEEL_STEP = 0.2;               // 휠 한 칸에 2^0.2(약 1.15)배
    private static final int SETTLE_DELAY_MS = 200;             // 휠이 이만큼 멈추면 단계를 정함
    private static final int ANIMATION_MS = 400;                // 화면 맞추기 애니메이션 시간
    private static final int CLICK_DISTANCE = 4;                // 이 거리(px) 이하로 움직이면 드래그가 아닌 클릭
    private static final double MAX_PITCH = Math.toRadians(60); // 최대 기울기 (D-030 첫 데모 값)
    private static final double KEY_ANGLE = Math.toRadians(5);  // Shift+화살표 한 번에 기울이기·돌리기 각도
    private static final int BALL_MARGIN = 12;                  // 구체 칸과 지도 오른쪽·아래 가장자리 사이 (px)
    private static final double MAX_RELIEF_OF_DISTANCE = 0.6;   // 둘레의 가장 높은 곳이 카메라 거리의 이 비율을 넘지 않게 최대 확대를 정함
    private static final double NEAR_RADIUS_M = 40_000;         // 최대 확대를 정할 때 살펴보는 둘레 반지름 (m)

    private static final Color SEA = new Color(0xd6eaf8);         // 연파랑 바다·바탕 (D-039)
    private static final Color REGION_FILL = new Color(0xd4eabf); // 연초록 한반도 (D-039)
    private static final Color REGION_STROKE = new Color(0x55664a);
    private static final Color REGION_HOVER = new Color(0xf2b84b);
    private static final Color REGION_SELECTED = new Color(0xd9822b);
    private static final Color CONTEXT_FILL = new Color(0xe5f1d8); // 흐린 배경 지역: 더 연한 초록
    private static final Color CONTEXT_STROKE = new Color(0xb2c7a0);
    private static final Color LABEL = new Color(0x36412e);     // 지역 색 위에서 명암비 4.5:1 이상 (음영이 진한 곳 포함)
    private static final Color FOCUS = new Color(0x2b2620);
    private static final Color TOOLTIP_BG = new Color(43, 38, 32, 217);
    private static final Color HINT_BG = new Color(255, 255, 255, 217);
    private static final Color MUTED = new Color(0x7a7266);
    private static final Color GRID = new Color(0x9cc3e4);       // 바다의 위도·경도 격자 (D-040)
    private static final double GRID_COARSEST_DEG = 4;          // 가장 굵은 격자 간격 (도). 확대할수록 반씩 잘게 나뉜다
    private static final int GRID_LEVELS = 7;                   // 4° → 2° → … → 0.0625°
    private static final double GRID_FADE_FROM_PX = 24;         // 격자 간격이 이 화면 px보다 좁으면 보이지 않고
    private static final double GRID_FADE_TO_PX = 96;           // 이만큼 넓어지면 다 보인다 (그 사이는 서서히)
    private static final int GRID_ALPHA = 150;                  // 다 보일 때 불투명도
    private static final int GRID_SEGMENTS = 24;                // 격자선 하나를 나눠 투영하는 마디 수

    private static final Stroke THIN = new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke OUTLINE = new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke FOCUS_RING = new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke LABEL_HALO = new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final int HIGHLIGHT_ALPHA = 200;              // 강조 색 불투명도 (지형 음영이 조금 비침)
    private static final double LABEL_PAD = 3;                   // 글씨 이미지 둘레 여백 (흰 테두리와 글자 삐침 자리)

    private static final String[] HINT = {
        "휠 위로: 확대 · 아래로: 축소 · 드래그: 이동 · 오른쪽 아래 구체 끌기: 기울이기(위아래)·돌리기(좌우) · 클릭: 들어가기 / 뉴스 좁히기",
        "키보드: Tab 지역 고르기 · Enter 들어가기 · Esc 뒤로 · Shift+화살표 기울이기·돌리기"};

    private final MapLayers layers;
    private final Set<String> specialCities;
    private final Terrain terrain;
    private final TerrainRenderer renderer;
    private final TiltBall tiltBall;               // 오른쪽 아래 기울이기·돌리기 구체 (D-042)

    private MapView view = MapView.KOREA;
    private List<MapRegion> current = List.of();   // 지금 들어간 지역들 (이름을 적고 Tab으로 고르는 대상)
    private MapRegion selected;                   // 고른 지역 (하위 지역이 없는 지역)
    private MapRegion hover;                      // 마우스 아래 지역
    private Point mouse;                          // 마지막 마우스 위치 (툴팁 자리)
    private int focusIndex = -1;                  // 키보드로 고른 지역 (current의 순번), 없으면 -1
    private boolean keyboardMode;                 // 마지막 조작이 키보드였으면 true (초점 테두리를 그때만 보임)

    private double k = 1;                         // 확대: 화면 좌표 = k × 지도 좌표 + (tx, ty)
    private double tx;
    private double ty;
    private double pitch;                         // 기울기 (라디안, 0 = 바로 위에서 봄)
    private double bearing;                       // 방향 (라디안, 북쪽 0에서 시계 방향)
    private boolean placed;                       // 화면 크기를 알고 처음 맞췄으면 true

    private Point lastPointer;                    // 마지막 휠 위치 (확대해 들어갈 지역을 찾을 때 씀)
    private Point pressPoint;                     // 마우스를 누른 위치
    private double pressTx;
    private double pressTy;
    private boolean dragging;
    private final Timer settleTimer;
    private Timer animation;

    // 그리기 캐시 (D-024 화면 부하, D-036): 모형은 움직이지 않고 카메라만 바뀐다. 카메라·단계가 바뀔 때만 프레임을 다시 그린다.
    // 프레임 = 모형 음영(TerrainRenderer) × 지역 그림(지역 경계를 모형 위로 투영해 화면 해상도로 그림). 늘 화면 배율로 그려 흐려지지 않는다.
    // 강조·이름·툴팁은 프레임 위에 매번 그린다 (가볍다).
    private BufferedImage regionImage;            // 이번 프레임의 지역 그림 (ARGB, 기기 픽셀 크기)
    private BufferedImage frame;                  // 마지막으로 그린 지형 프레임
    private double[] frameKey;                    // 그 프레임의 카메라·크기·화면 배율 (같으면 다시 그리지 않음)
    private MapView frameView;
    private double deviceScale = 1;               // 화면 배율 (레티나 2)
    private List<Label> labels = List.of();       // 들어간 지역의 이름 글씨 (단계·화면 배율이 바뀔 때 만든다)
    private double labelScale;                    // 이름 글씨 이미지를 만든 화면 배율
    private List<LabelPlacer.Box> labelBoxes = List.of();   // 이름 자리 (화면 좌표)
    private double[] labelKey;                    // 이름 자리를 정한 카메라 (바뀌면 자리를 다시 정한다)
    private double shownScale;                    // 마지막으로 알린 배율 (소수 둘째 자리)
    private Rectangle tooltipBounds;              // 마지막으로 그린 툴팁 자리 (그 부분만 다시 그릴 때 씀)

    /**
     * 지역 이름 글씨 하나. 흰 테두리를 두른 글씨를 작은 이미지에 미리 그려 두고, 매 프레임에는 이 이미지만 붙인다.
     *
     * @param region 지역
     * @param sprite 글씨 이미지 (기기 픽셀 크기, 이미지 가운데가 글씨 가운데)
     * @param w      글씨 너비 (겹침 판단용, 화면 px)
     * @param h      글씨 높이 (겹침 판단용, 화면 px)
     */
    private record Label(MapRegion region, BufferedImage sprite, double w, double h) {
    }

    /**
     * 지도 레이어와 지형으로 패널을 만들고 마우스·키보드·크기 변경 이벤트를 연결한다. 첫 화면은 1단계(대한민국)다.
     *
     * @param layers  단계별 지도 레이어
     * @param terrain 지형 높이
     */
    public MapPanel(MapLayers layers, Terrain terrain) {
        this.layers = layers;
        this.terrain = terrain;
        this.renderer = new TerrainRenderer(terrain);
        this.specialCities = layers.specialCities();
        setBackground(SEA);
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);   // Tab을 지역 고르기에 쓴다 (끝에서 다음 구성 요소로 넘김)
        getAccessibleContext().setAccessibleName("한반도 지도");

        settleTimer = new Timer(SETTLE_DELAY_MS, e -> settle());
        settleTimer.setRepeats(false);

        setLayout(null);   // 구체 칸은 onResize()에서 오른쪽 아래에 놓는다
        tiltBall = new TiltBall(this::setAngles);
        add(tiltBall);

        MouseHandler mouseHandler = new MouseHandler();
        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);
        addMouseWheelListener(mouseHandler);
        addKeyListener(new KeyAdapter() {
            /**
             * 키를 누르면 onKey로 넘긴다.
             *
             * @param e 키 이벤트
             */
            @Override
            public void keyPressed(KeyEvent e) {
                onKey(e);
            }
        });
        addFocusListener(new FocusHandler());
        addComponentListener(new ComponentAdapter() {
            /**
             * 패널 크기가 바뀌면 onResize로 넘긴다.
             *
             * @param e 크기 변경 이벤트
             */
            @Override
            public void componentResized(ComponentEvent e) {
                onResize();
            }
        });
        setView(MapView.KOREA);
    }

    /**
     * 지금 단계를 돌려준다.
     *
     * @return 지금 단계
     */
    public MapView getView() {
        return view;
    }

    /**
     * 고른 지역을 돌려준다.
     *
     * @return 고른 지역, 없으면 null
     */
    public MapRegion getSelected() {
        return selected;
    }

    /**
     * 1단계 화면을 1로 본 지금 배율을 돌려준다.
     *
     * @return 배율
     */
    public double getScaleRatio() {
        return placed ? k / home(MapView.KOREA)[0] : 1;
    }

    /**
     * 한 단계 위 화면으로 돌아간다 (뒤로 버튼, Esc).
     */
    public void goBack() {
        MapView parent = view.parent();
        if (parent != null) {
            goTo(parent);
        }
    }

    // ---------------------------------------------------------------- 단계 바꾸기

    /**
     * 단계를 바꾸고 그 단계의 지역이 가운데에 꽉 차도록 부드럽게 움직인다.
     *
     * @param v 바꿀 단계
     */
    private void goTo(MapView v) {
        setView(v);
        animateTo(home(v));
    }

    /**
     * 단계를 바꾸고 이름·Tab 대상 지역을 다시 정한다. 단계가 실제로 바뀌면 고른 지역을 지우고 {@link #PROP_VIEW}를 보낸다.
     * 키보드로 조작하던 중이면 새 단계의 첫 지역을 고른다.
     *
     * @param v 바꿀 단계
     */
    private void setView(MapView v) {
        MapView old = view;
        boolean changed = !v.sameAs(old) || current.isEmpty();
        view = v;
        current = layers.layer(v.level()).stream().filter(r -> !isContext(r)).toList();
        labels = makeLabels(current);
        if (changed) {
            selected = null;
            hover = null;
            focusIndex = hasFocus() && keyboardMode && !current.isEmpty() ? 0 : -1;
            firePropertyChange(PROP_VIEW, old, v);
        }
        repaint();
    }

    /**
     * 지역을 고른 것으로 표시하고 {@link #PROP_SELECTED}를 보낸다.
     *
     * @param region 고른 지역
     */
    private void select(MapRegion region) {
        MapRegion old = selected;
        selected = region;
        firePropertyChange(PROP_SELECTED, old, region);
        repaint();
    }

    /**
     * 지역을 클릭(또는 Enter)하면 하위 지역이 있는 곳은 들어가고, 없는 곳은 고른다.
     * 흐린 배경의 시·군·구를 누르면 그 시·도로, 배경의 다른 특례시 구를 누르면 그 특례시로 옮긴다.
     *
     * @param region 클릭한 지역
     */
    private void handleClick(MapRegion region) {
        boolean context = isContext(region);
        if (context && "sigungu".equals(region.level())) {
            MapRegion sido = layers.findSido(region.parentCode());
            if (sido != null) {
                goTo(new MapView(2, sido, null));
            }
        } else if (context && "gu".equals(region.level())) {
            MapRegion city = layers.findSigungu(region.parentCode());
            if (city != null && layers.findSido(city.parentCode()) != null) {
                goTo(cityView(city));
            }
        } else if (!MapLayers.hasChildren(region, specialCities)) {
            select(region);
            goTo(view);   // 움직이는 도중에 클릭했으면 지금 단계 화면으로 다시 맞춘다
        } else if ("nation".equals(region.level())) {
            goTo(MapView.KOREA);
        } else if ("sido".equals(region.level())) {
            goTo(new MapView(2, region, null));
        } else {
            goTo(cityView(region));
        }
    }

    /**
     * 지금 배율과 위치를 보고 들어갈지·나올지·옆 지역으로 옮길지 정한 뒤, 그 지역이 가운데에 꽉 차도록 맞춘다.
     * 휠이 멈췄을 때, 드래그가 끝났을 때 부른다.
     */
    private void settle() {
        if (!placed) {
            return;
        }
        double ratio = k / home(view)[0];
        Point2D center = worldCenter();
        MapView next = view;
        if (ratio >= ZOOM_IN_STEP) {
            Point2D point = lastPointer == null ? center : pickAt(lastPointer);
            MapView child = childAt(next, point);
            while (child != null) {
                next = child;
                child = childAt(next, point);
                if (child != null && k < home(child)[0]) {
                    break;
                }
            }
        } else if (ratio <= ZOOM_OUT_STEP) {
            next = Objects.requireNonNullElse(next.parent(), next);
            while (next.parent() != null && k <= home(next)[0] * ZOOM_OUT_STEP) {
                next = next.parent();
            }
        } else {
            next = sameLevelAt(next, center);
        }
        lastPointer = null;
        goTo(next);
    }

    /**
     * 주어진 위치에 있는 한 단계 아래 단계를 찾는다.
     *
     * @param v     지금 단계
     * @param point 지도 좌표
     * @return 한 단계 아래 단계, 없으면 null
     */
    private MapView childAt(MapView v, Point2D point) {
        switch (v.level()) {
            case 0:
                return enterableAt(layers.nation(), point) != null ? MapView.KOREA : null;
            case 1: {
                MapRegion sido = enterableAt(layers.sido(), point);
                return sido != null ? new MapView(2, sido, null) : null;
            }
            case 2: {
                String sidoCode = v.sido().code();
                MapRegion city = enterableAt(layers.sigungu().stream()
                        .filter(r -> sidoCode.equals(r.parentCode())).toList(), point);
                return city != null ? new MapView(3, v.sido(), city) : null;
            }
            default:
                return null;
        }
    }

    /**
     * 같은 단계에서 화면 가운데에 있는 지역을 찾는다. 드래그로 옆 시·도(또는 특례시)로 옮겼을 때 쓴다.
     *
     * @param v     지금 단계
     * @param point 화면 가운데의 지도 좌표
     * @return 가운데 지역의 단계, 없으면 지금 단계 그대로
     */
    private MapView sameLevelAt(MapView v, Point2D point) {
        if (v.level() == 2) {
            MapRegion sido = enterableAt(layers.sido(), point);
            if (sido != null) {
                return new MapView(2, sido, null);
            }
        }
        if (v.level() == 3) {
            MapRegion city = enterableAt(layers.sigungu(), point);
            if (city != null) {
                return cityView(city);
            }
        }
        return v;
    }

    /**
     * 주어진 위치를 품고 있으면서 하위 지역(들어갈 단계)이 있는 지역을 찾는다.
     *
     * @param regions 찾을 지역 목록
     * @param point   지도 좌표
     * @return 찾은 지역, 없으면 null
     */
    private MapRegion enterableAt(List<MapRegion> regions, Point2D point) {
        return regions.stream()
                .filter(r -> MapLayers.hasChildren(r, specialCities) && contains(r, point))
                .findFirst().orElse(null);
    }

    /**
     * 특례시 하나를 고른 3단계를 만든다.
     *
     * @param city 특례시(시·군·구)
     * @return 그 특례시의 3단계
     */
    private MapView cityView(MapRegion city) {
        return new MapView(3, layers.findSido(city.parentCode()), city);
    }

    /**
     * 지역이 지금 들어간 지역 밖의 흐린 배경인지 알려 준다.
     *
     * @param region 지금 단계 레이어의 지역
     * @return 배경이면 true
     */
    private boolean isContext(MapRegion region) {
        if (view.level() == 2) {
            return !view.sido().code().equals(region.parentCode());
        }
        if (view.level() == 3) {
            return !view.city().code().equals(region.parentCode());
        }
        return false;
    }

    /**
     * 화면 좌표 아래에 있는 지금 단계 레이어의 지역을 찾는다. 기울인 화면에서는 그 점에 보이는 지형 위 지점으로 찾는다.
     *
     * @param p 화면 좌표
     * @return 지역, 없으면 null
     */
    private MapRegion regionAt(Point p) {
        Point2D w = pickAt(p);
        return layers.layer(view.level()).stream()
                .filter(r -> contains(r, w))
                .findFirst().orElse(null);
    }

    /**
     * 지역이 지도 좌표의 한 점을 품고 있는지 알려 준다. 감싸는 사각형으로 먼저 걸러 도형 검사를 줄인다.
     *
     * @param region 지역
     * @param point  지도 좌표
     * @return 품고 있으면 true
     */
    private static boolean contains(MapRegion region, Point2D point) {
        return region.bounds().contains(point) && region.shape().contains(point);
    }

    // ---------------------------------------------------------------- 확대·이동

    /**
     * 사각형(지도 좌표)이 화면 가운데에 꽉 차게 보이는 확대·이동 값을 계산한다.
     *
     * @param b 맞출 사각형
     * @return {k, tx, ty}
     */
    private double[] fit(Rectangle2D b) {
        double scale = Math.min(getWidth() / b.getWidth(), getHeight() / b.getHeight()) * FIT_PADDING;
        return centeredOn(scale, b.getCenterX(), b.getCenterY());
    }

    /**
     * 지도 좌표의 한 점이 화면 가운데에 오는 확대·이동 값을 만든다.
     *
     * @param scale 배율
     * @param x     가운데에 둘 지도 좌표 x
     * @param y     가운데에 둘 지도 좌표 y
     * @return {k, tx, ty}
     */
    private double[] centeredOn(double scale, double x, double y) {
        return new double[] {scale, getWidth() / 2.0 - scale * x, getHeight() / 2.0 - scale * y};
    }

    /**
     * 지금 확대·이동 값을 돌려준다.
     *
     * @return {k, tx, ty}
     */
    private double[] transform() {
        return new double[] {k, tx, ty};
    }

    /**
     * 화면 가운데의 지도 좌표를 구한다.
     *
     * @return 지도 좌표
     */
    private Point2D worldCenter() {
        return new Point2D.Double((getWidth() / 2.0 - tx) / k, (getHeight() / 2.0 - ty) / k);
    }

    /**
     * 단계마다 기준이 되는 화면(그 단계의 지역이 가운데에 꽉 찬 화면)의 확대·이동 값을 돌려준다.
     *
     * @param v 단계
     * @return {k, tx, ty}
     */
    private double[] home(MapView v) {
        return switch (v.level()) {
            case 0 -> fit(layers.peninsulaBounds());
            case 1 -> fit(layers.southBounds());
            default -> fit(v.entered().bounds());
        };
    }

    /**
     * 지금 확대·이동·기울기·방향으로 카메라를 만든다.
     *
     * @return 카메라
     */
    private Camera camera() {
        Point2D c = worldCenter();
        return new Camera(k, tx, ty, pitch, bearing, getWidth(), getHeight(), terrain.pivotAt(c.getX(), c.getY()));
    }

    /**
     * 화면 좌표를 높이 0인 땅의 지도 좌표로 바꾼다 (확대·이동 계산용). 기울기 0°·방향 0°이면 2D와 같다.
     *
     * @param p 화면 좌표
     * @return 지도 좌표
     */
    private Point2D toWorld(Point2D p) {
        return camera().ground(p.getX(), p.getY());
    }

    /**
     * 화면 좌표에 보이는 지형 위 지점의 지도 좌표를 구한다 (클릭·마우스 올림 판정, D-030).
     *
     * @param p 화면 좌표
     * @return 지도 좌표
     */
    private Point2D pickAt(Point2D p) {
        return camera().pick(p.getX(), p.getY(), terrain.maxHeight(), renderer::surfaceHeight);
    }

    /**
     * 지도 좌표(지형 높이 포함)를 화면 좌표로 바꾼다.
     *
     * @param p 지도 좌표
     * @return 화면 좌표, 카메라 뒤에 있으면 null
     */
    private Point2D toScreen(Point2D p) {
        double[] out = new double[3];
        boolean front = camera().project(p.getX(), p.getY(), renderer.surfaceHeight(p.getX(), p.getY()), out);
        return front ? new Point2D.Double(out[0], out[1]) : null;
    }

    /**
     * 기울기·방향을 바꾼다. 기울기는 0~최대값으로, 방향은 0~360°로 맞춘다.
     *
     * @param newPitch   기울기 (라디안)
     * @param newBearing 방향 (라디안)
     */
    private void setAngles(double newPitch, double newBearing) {
        double full = Math.PI * 2;
        pitch = Math.max(0, Math.min(MAX_PITCH, newPitch));
        bearing = ((newBearing % full) + full) % full;
        tiltBall.show(pitch, bearing);
        updateHover();
        repaint();
    }

    /**
     * 확대·이동 값을 바로 바꾼다.
     *
     * @param t {k, tx, ty}
     */
    private void setTransform(double[] t) {
        k = t[0];
        tx = t[1];
        ty = t[2];
        updateHover();
        repaint();
        double scale = Math.round(getScaleRatio() * 100) / 100.0;
        double old = shownScale;
        shownScale = scale;
        firePropertyChange(PROP_SCALE, old, scale);   // 값이 같으면 보내지 않는다 (이동만 할 때 위쪽 표시를 고치지 않음)
    }

    /**
     * 마우스를 움직이지 않아도 지도가 움직이면(휠 확대, 애니메이션) 마우스 아래 지역이 바뀌므로 강조할 지역을 다시 찾는다.
     */
    private void updateHover() {
        if (mouse == null || dragging) {
            return;
        }
        MapRegion now = regionAt(mouse);
        if (now != hover) {
            hover = now;
            setCursor(hover != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
        }
    }

    /**
     * 화면의 한 점을 중심으로 확대·축소한다. 배율은 한반도 전체의 절반부터, 가장 높은 산이 카메라에 닿지 않는 배율까지로 제한한다
     * (D-034: 모형이 고정되어 있어 가까이 갈수록 산이 커 보인다. 그래도 지금 단계의 기준 화면보다는 더 볼 수 있게 한다).
     * 그 점 아래의 땅이 그대로 그 점에 남도록 화면 가운데의 지도 좌표를 옮긴다 (기울이거나 돌려도 같다).
     *
     * @param p      중심 화면 좌표
     * @param factor 곱할 배율 (1보다 크면 확대)
     */
    private void zoomAt(Point p, double factor) {
        double minK = home(MapView.PENINSULA)[0] * 0.5;
        Point2D center = worldCenter();
        double near = Terrain.units(NEAR_RADIUS_M);
        double rise = terrain.maxNear(center.getX(), center.getY(), near) - terrain.pivotAt(center.getX(), center.getY());
        double maxK = Math.max(MAX_RELIEF_OF_DISTANCE * Camera.DISTANCE_PER_HEIGHT * getHeight()
                        / Math.max(rise, terrain.thickness() * 0.2),
                home(view)[0] * ZOOM_IN_STEP);
        double nk = Math.max(minK, Math.min(maxK, k * factor));
        Point2D w = toWorld(p);
        Point2D c = worldCenter();
        double r = k / nk;
        setTransform(centeredOn(nk, w.getX() + (c.getX() - w.getX()) * r, w.getY() + (c.getY() - w.getY()) * r));
    }

    /**
     * 지금 확대·이동 값에서 목표 값으로 부드럽게 옮긴다 (javax.swing.Timer, 화면 스레드에서 돎).
     * 화면 가운데의 지도 좌표와 배율의 로그 값을 함께 옮긴다.
     *
     * @param target 목표 {k, tx, ty}
     */
    private void animateTo(double[] target) {
        stopAnimation();
        if (!placed || !hasArea()) {
            return;   // 크기가 0이면 다시 커질 때 onResize()가 맞춘다
        }
        double cx = getWidth() / 2.0;
        double cy = getHeight() / 2.0;
        Point2D from = worldCenter();
        double fromK = k;
        double toX = (cx - target[1]) / target[0];
        double toY = (cy - target[2]) / target[0];
        long start = System.nanoTime();
        animation = new Timer(frameIntervalMs(), null);
        animation.addActionListener(e -> {
            double t = Math.min(1, (System.nanoTime() - start) / 1e6 / ANIMATION_MS);
            double s = easeInOut(t);
            double nk = Math.exp(Math.log(fromK) + (Math.log(target[0]) - Math.log(fromK)) * s);
            double wx = from.getX() + (toX - from.getX()) * s;
            double wy = from.getY() + (toY - from.getY()) * s;
            setTransform(new double[] {nk, cx - nk * wx, cy - nk * wy});
            if (t >= 1) {
                stopAnimation();
            }
        });
        animation.start();
    }

    /**
     * 애니메이션 한 프레임의 간격을 화면 주사율에 맞춰 정한다 (60Hz면 16ms, 120Hz면 8ms).
     * 주사율보다 자주 그려도 화면에는 보이지 않으므로 그만큼만 그린다.
     *
     * @return 프레임 간격 (ms), 주사율을 모르면 60Hz 기준
     */
    private int frameIntervalMs() {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        int hz = gc == null ? DisplayMode.REFRESH_RATE_UNKNOWN : gc.getDevice().getDisplayMode().getRefreshRate();
        return 1000 / (hz > 0 ? hz : 60);
    }

    /**
     * 움직이고 있는 애니메이션을 멈춘다.
     */
    private void stopAnimation() {
        if (animation != null) {
            animation.stop();
            animation = null;
        }
    }

    /**
     * 패널에 그릴 넓이가 있는지 알려 준다. 분할 막대로 지도를 끝까지 접으면 너비가 0이 된다.
     *
     * @return 너비와 높이가 모두 0보다 크면 true
     */
    private boolean hasArea() {
        return getWidth() > 0 && getHeight() > 0;
    }

    /**
     * 처음과 끝이 느린 이징 곡선 (cubic in-out).
     *
     * @param t 0~1 시간
     * @return 0~1 진행률
     */
    private static double easeInOut(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    /**
     * 창 크기가 바뀌면 구체 칸을 오른쪽 아래에 다시 놓고, 지금 단계의 지역을 화면 가운데에 다시 맞춘다.
     */
    private void onResize() {
        Dimension ball = tiltBall.getPreferredSize();
        tiltBall.setBounds(getWidth() - ball.width - BALL_MARGIN, getHeight() - ball.height - BALL_MARGIN,
                ball.width, ball.height);
        if (!hasArea()) {
            return;
        }
        stopAnimation();
        placed = true;
        setTransform(home(view));
    }

    // ---------------------------------------------------------------- 키보드

    /**
     * 키보드 동작: Tab·Shift+Tab으로 지역 고르기, Enter·스페이스로 클릭과 같은 동작, Shift+화살표로 기울이기·돌리기.
     *
     * @param e 키 이벤트
     */
    private void onKey(KeyEvent e) {
        keyboardMode = true;
        switch (e.getKeyCode()) {
            case KeyEvent.VK_TAB -> {
                moveFocus(e.isShiftDown() ? -1 : 1);
                e.consume();
            }
            case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                if (focusIndex >= 0 && focusIndex < current.size()) {
                    handleClick(current.get(focusIndex));
                }
                e.consume();
            }
            case KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT -> {
                if (e.isShiftDown()) {
                    turnByKey(e.getKeyCode());
                    e.consume();
                }
            }
            default -> {
                // 그 밖의 키는 쓰지 않는다 (Esc는 창 전체 단축키)
            }
        }
    }

    /**
     * Shift+화살표로 기울이거나 돌린다 (Google Maps와 같음): 위·아래 = 기울기 늘리기·줄이기, 왼쪽·오른쪽 = 방향 돌리기.
     *
     * @param keyCode 화살표 키 코드
     */
    private void turnByKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.VK_UP -> setAngles(pitch + KEY_ANGLE, bearing);
            case KeyEvent.VK_DOWN -> setAngles(pitch - KEY_ANGLE, bearing);
            case KeyEvent.VK_LEFT -> setAngles(pitch, bearing - KEY_ANGLE);
            default -> setAngles(pitch, bearing + KEY_ANGLE);
        }
    }

    /**
     * 키보드 초점을 다음(또는 이전) 지역으로 옮긴다. 끝을 넘으면 다음(이전) 구성 요소로 초점을 넘긴다.
     *
     * @param step 1이면 다음, -1이면 이전
     */
    private void moveFocus(int step) {
        int next = focusIndex < 0 && step < 0 ? current.size() - 1 : focusIndex + step;
        if (next < 0 || next >= current.size()) {
            focusIndex = -1;
            repaint();
            if (step > 0) {
                transferFocus();
            } else {
                transferFocusBackward();
            }
            return;
        }
        focusIndex = next;
        repaint();
    }

    /**
     * 키보드로 지도에 초점이 들어오면 첫(Shift+Tab이면 마지막) 지역을 고르고, 나가면 지운다.
     * 마우스로 눌러 초점이 온 경우에는 지역을 고르지 않는다.
     */
    private final class FocusHandler implements FocusListener {

        /**
         * 초점을 얻었을 때 들어온 방향에 따라 지역을 고른다.
         *
         * @param e 초점 이벤트
         */
        @Override
        public void focusGained(FocusEvent e) {
            if (e.getCause() == FocusEvent.Cause.TRAVERSAL_FORWARD) {
                keyboardMode = true;
                focusIndex = current.isEmpty() ? -1 : 0;
            } else if (e.getCause() == FocusEvent.Cause.TRAVERSAL_BACKWARD) {
                keyboardMode = true;
                focusIndex = current.size() - 1;
            }
            repaint();
        }

        /**
         * 초점을 잃으면 키보드로 고른 지역을 지운다.
         *
         * @param e 초점 이벤트
         */
        @Override
        public void focusLost(FocusEvent e) {
            focusIndex = -1;
            repaint();
        }
    }

    // ---------------------------------------------------------------- 마우스

    /**
     * 마우스 누르기·끌기·놓기·움직이기·휠을 처리한다.
     */
    private final class MouseHandler extends MouseAdapter {

        /**
         * 누른 위치와 그때의 이동 값을 기억하고, 움직이던 애니메이션과 휠 판단을 멈춘다. 키보드로 고른 지역은 지운다.
         *
         * @param e 마우스 이벤트
         */
        @Override
        public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            keyboardMode = false;
            focusIndex = -1;
            stopAnimation();
            settleTimer.stop();
            pressPoint = e.getPoint();
            pressTx = tx;
            pressTy = ty;
            dragging = false;
        }

        /**
         * 누른 채 CLICK_DISTANCE보다 많이 움직이면 지도를 끌어 옮긴다. 누른 곳의 땅이 마우스를 따라온다.
         * 기울이기·돌리기는 오른쪽 아래 구체로 한다 (D-042).
         *
         * @param e 마우스 이벤트
         */
        @Override
        public void mouseDragged(MouseEvent e) {
            if (pressPoint == null) {
                return;
            }
            double dx = e.getX() - pressPoint.x;
            double dy = e.getY() - pressPoint.y;
            if (!dragging && Math.hypot(dx, dy) <= CLICK_DISTANCE) {
                return;
            }
            dragging = true;
            setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            // 누를 때의 화면에서 누른 점과 지금 점 아래의 땅 차이만큼 가운데를 옮긴다 (기울기 0°이면 2D처럼 dx, dy만큼)
            double nowTx = tx;
            double nowTy = ty;
            tx = pressTx;
            ty = pressTy;
            Point2D from = toWorld(pressPoint);
            Point2D to = toWorld(e.getPoint());
            Point2D c = worldCenter();
            tx = nowTx;
            ty = nowTy;
            double[] t = centeredOn(k, c.getX() + from.getX() - to.getX(), c.getY() + from.getY() - to.getY());
            tx = t[1];
            ty = t[2];
            repaint();
        }

        /**
         * 드래그였으면 단계를 정해 화면을 맞추고, 클릭이었으면 그 지역을 클릭한 것으로 처리한다.
         *
         * @param e 마우스 이벤트
         */
        @Override
        public void mouseReleased(MouseEvent e) {
            if (pressPoint == null) {
                return;
            }
            setCursor(Cursor.getDefaultCursor());
            MapRegion region = dragging ? null : regionAt(e.getPoint());
            if (region != null && SwingUtilities.isLeftMouseButton(e)) {
                handleClick(region);
            } else {
                settle();
            }
            pressPoint = null;
            dragging = false;
            repaint();   // 멈췄으니 선명하게 다시 그린다
        }

        /**
         * 마우스 아래 지역이 바뀌면 강조를 바꾸고, 같은 지역이면 툴팁 자리만 다시 그린다.
         *
         * @param e 마우스 이벤트
         */
        @Override
        public void mouseMoved(MouseEvent e) {
            mouse = e.getPoint();
            MapRegion now = regionAt(mouse);
            if (now != hover) {
                hover = now;
                setCursor(hover != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                repaint();
            } else if (hover != null && tooltipBounds != null) {
                // 같은 지역 안에서 움직이면 툴팁 자리만 다시 그린다 (지도 전체를 다시 그리지 않음)
                repaint(tooltipBounds);
                repaint(tooltipRect(mouse, tooltipBounds.width - 2, tooltipBounds.height - 2));
            }
        }

        /**
         * 마우스가 지도 밖으로 나가면 강조와 툴팁을 지운다.
         *
         * @param e 마우스 이벤트
         */
        @Override
        public void mouseExited(MouseEvent e) {
            mouse = null;
            hover = null;
            repaint();
        }

        /**
         * 휠·두 손가락 스크롤로 마우스 위치를 중심으로 확대·축소한다. 휠이 멈추면 settle()로 단계를 정한다.
         * Shift가 눌린 휠(가로 스크롤)은 쓰지 않는다.
         *
         * @param e 휠 이벤트
         */
        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            double rotation = e.getPreciseWheelRotation();
            if (e.isShiftDown() || rotation == 0) {
                return;
            }
            stopAnimation();
            zoomAt(e.getPoint(), Math.pow(2, (SCROLL_DOWN_ZOOMS_IN ? 1 : -1) * rotation * WHEEL_STEP));
            lastPointer = e.getPoint();
            settleTimer.restart();
        }
    }

    // ---------------------------------------------------------------- 그리기

    /**
     * 지도를 그린다. 지형 프레임(지역 그림을 입힌 3D 지형)을 붙이고, 그 위에 강조·이름·툴팁·조작 안내를 그린다.
     * 움직이는 중(애니메이션·드래그·휠·키)이면 낮은 해상도로 빠르게, 멈춰 있으면 화면 배율로 선명하게 그린다.
     *
     * @param g 그래픽 컨텍스트
     */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!placed || !hasArea()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            deviceScale = g2.getTransform().getScaleX();
            if (labelScale != deviceScale) {
                labels = makeLabels(current);   // 다른 배율의 모니터로 옮겼으면 글씨 이미지를 다시 만든다
            }
            drawTerrain(g2);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            paintHighlights(g2);
            paintLabels(g2);
            paintTooltip(g2);
            paintHint(g2);
        } finally {
            g2.dispose();
        }
    }

    /**
     * 지형 프레임을 그린다. 카메라·단계·크기가 마지막 프레임과 같으면(툴팁만 움직일 때 등) 다시 그리지 않고 붙인다.
     * 움직이는 중에도 늘 화면 배율로 그려, 움직일 때 흐려졌다가 멈추면 선명해지는 일이 없다 (D-036).
     *
     * @param g2 그래픽 컨텍스트
     */
    private void drawTerrain(Graphics2D g2) {
        double[] key = {k, tx, ty, pitch, bearing, getWidth(), getHeight(), deviceScale};
        if (frame == null || !Arrays.equals(key, frameKey) || !view.sameAs(frameView)) {
            Camera cam = camera();
            int w = Math.max(1, (int) Math.ceil(getWidth() * deviceScale));
            int h = Math.max(1, (int) Math.ceil(getHeight() * deviceScale));
            renderer.shade(cam, w, h, deviceScale);   // 먼저 칠해 둔 깊이로 지역 경계선의 가려진 부분을 뺀다
            renderRegions(cam, w, h);
            frame = renderer.compose(regionImage, SEA.getRGB());
            frameKey = key;
            frameView = view;
        }
        g2.drawImage(frame, 0, 0, getWidth(), getHeight(), null);
    }

    /**
     * 지금 단계의 지역 그림을 화면 크기 이미지에 그린다. 지역 경계를 모형 높이에 올려 투영하므로 지형 위에 정확히 얹히고,
     * 화면 해상도로 그려 경계선이 선명하다. 바다는 투명하게 둔다 (렌더러가 바다 색으로 칠한다).
     *
     * @param cam 카메라
     * @param w   이미지 너비 (픽셀)
     * @param h   이미지 높이 (픽셀)
     */
    private void renderRegions(Camera cam, int w, int h) {
        if (regionImage == null || regionImage.getWidth() != w || regionImage.getHeight() != h) {
            regionImage = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        }
        Arrays.fill(((DataBufferInt) regionImage.getRaster().getDataBuffer()).getData(), 0);
        Graphics2D g = regionImage.createGraphics();
        try {
            g.scale(deviceScale, deviceScale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Rectangle2D seen = TerrainRenderer.visibleGround(cam, getWidth(), getHeight());
            double margin = Math.max(seen.getWidth(), seen.getHeight()) * 0.5;
            seen.setRect(seen.getX() - margin, seen.getY() - margin, seen.getWidth() + margin * 2, seen.getHeight() + margin * 2);
            paintGrid(g, cam, seen);
            paintRegions(g, cam, seen);
        } finally {
            g.dispose();
        }
    }

    /**
     * 화면 장치와 같은 픽셀 형식의 이미지를 만든다. 형식 변환 없이 바로 붙일 수 있어(그래픽 가속) 그리기가 빠르다.
     *
     * @param w            가로 픽셀 수
     * @param h            세로 픽셀 수
     * @param transparency {@link Transparency#OPAQUE} 또는 {@link Transparency#TRANSLUCENT}
     * @return 이미지
     */
    private BufferedImage compatibleImage(int w, int h, int transparency) {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        if (gc != null) {
            return gc.createCompatibleImage(w, h, transparency);
        }
        int type = transparency == Transparency.OPAQUE ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB;
        return new BufferedImage(w, h, type);   // 아직 화면에 붙기 전
    }

    /**
     * 바다에 위도·경도 격자를 그린다 (D-040). 격자는 바다 높이(0)에 놓여 모형과 함께 기울고 돈다. 지역은 이 위에 그려 육지가 덮는다.
     * 간격이 다른 여러 격자를 화면에서의 간격에 따라 서서히 보이게 해, 확대·축소할 때 선이 갑자기 생기거나 사라지지 않는다.
     *
     * @param g2   그래픽 컨텍스트 (화면 px)
     * @param cam  카메라
     * @param area 그릴 지도 좌표 범위
     */
    private void paintGrid(Graphics2D g2, Camera cam, Rectangle2D area) {
        double west = Math.toDegrees(area.getMinX());
        double east = Math.toDegrees(area.getMaxX());
        double north = Math.toDegrees(Math.atan(Math.sinh(-area.getMinY())));
        double south = Math.toDegrees(Math.atan(Math.sinh(-area.getMaxY())));
        g2.setStroke(THIN);
        double step = GRID_COARSEST_DEG;
        for (int level = 0; level < GRID_LEVELS; level++, step /= 2) {
            double px = Math.toRadians(step) * k;   // 화면에서의 격자 간격 (가운데 기준)
            double t = (px - GRID_FADE_FROM_PX) / (GRID_FADE_TO_PX - GRID_FADE_FROM_PX);
            if (t <= 0) {
                break;   // 더 잘게 나눈 격자는 더 촘촘해 보이지 않는다
            }
            t = Math.min(1, t);
            g2.setColor(new Color(GRID.getRed(), GRID.getGreen(), GRID.getBlue(), (int) (GRID_ALPHA * t * t * (3 - 2 * t))));
            for (double lon = Math.ceil(west / step) * step; lon <= east; lon += step) {
                if (level == 0 || Math.abs(Math.IEEEremainder(lon, step * 2)) > 1e-9) {   // 굵은 격자와 겹치는 선은 한 번만
                    g2.draw(gridLine(cam, lon, north, lon, south));
                }
            }
            for (double lat = Math.ceil(south / step) * step; lat <= north; lat += step) {
                if (level == 0 || Math.abs(Math.IEEEremainder(lat, step * 2)) > 1e-9) {
                    g2.draw(gridLine(cam, west, lat, east, lat));
                }
            }
        }
    }

    /**
     * 경도·위도로 준 두 점 사이의 격자선을 바다 높이에 놓고 마디마다 투영한다. 카메라 뒤로 가는 마디는 건너뛴다.
     *
     * @param lon0 시작 경도
     * @param lat0 시작 위도
     * @param lon1 끝 경도
     * @param lat1 끝 위도
     * @param cam  카메라
     * @return 화면 좌표의 선
     */
    private static Shape gridLine(Camera cam, double lon0, double lat0, double lon1, double lat1) {
        Path2D line = new Path2D.Double();
        double[] p = new double[3];
        boolean open = false;
        for (int i = 0; i <= GRID_SEGMENTS; i++) {
            double f = (double) i / GRID_SEGMENTS;
            Point2D w = GeoJsonReader.project(lon0 + (lon1 - lon0) * f, lat0 + (lat1 - lat0) * f);
            if (cam.project(w.getX(), w.getY(), 0, p)) {
                if (open) {
                    line.lineTo(p[0], p[1]);
                } else {
                    line.moveTo(p[0], p[1]);
                    open = true;
                }
            } else {
                open = false;
            }
        }
        return line;
    }

    /**
     * 지금 단계의 레이어를 그린다 (지역 그림용). 순서: 흐린 배경 → 들어간 지역의 굵은 선 → 들어간 지역 채우기 → 얇은 경계선.
     * 굵은 선의 안쪽 절반은 지역 채우기로 덮여, 상위 지역의 바깥 경계만 굵게 남는다. 화면 밖 지역은 건너뛴다.
     *
     * @param g2      그래픽 컨텍스트 (화면 px)
     * @param cam     카메라 (지역 경계를 모형 높이에 올려 투영)
     * @param visible 화면에 보이는 지도 좌표 범위 (넉넉히)
     */
    private void paintRegions(Graphics2D g2, Camera cam, Rectangle2D visible) {
        g2.setStroke(THIN);
        for (MapRegion r : layers.layer(view.level())) {
            if (isContext(r) && r.bounds().intersects(visible)) {
                g2.setColor(CONTEXT_FILL);
                g2.fill(projectShape(cam, r.shape(), false));
                g2.setColor(CONTEXT_STROKE);
                g2.draw(projectShape(cam, r.shape(), true));
            }
        }

        List<MapRegion> shown = current.stream().filter(r -> r.bounds().intersects(visible)).toList();
        List<Shape> fills = shown.stream().map(r -> projectShape(cam, r.shape(), false)).toList();
        List<Shape> lines = shown.stream().map(r -> projectShape(cam, r.shape(), true)).toList();
        g2.setColor(REGION_STROKE);
        g2.setStroke(OUTLINE);
        for (int i = 0; i < shown.size(); i++) {
            // 1단계부터는 북한을 뺀 지역들만 굵은 선으로 감싼다 (0단계는 한반도 전체)
            if (view.level() == 0 || !MapLayers.NORTH.equals(shown.get(i).code())) {
                g2.draw(lines.get(i));
            }
        }
        g2.setStroke(THIN);
        for (int i = 0; i < shown.size(); i++) {
            g2.setColor(REGION_FILL);
            g2.fill(fills.get(i));
            g2.setColor(REGION_STROKE);
            g2.draw(lines.get(i));
        }
    }

    /**
     * 마우스 아래 지역·고른 지역의 색과 키보드 초점 테두리를 지형 위에 그린다 (지역 하나씩이라 가볍다).
     * 경계를 지형 높이에 올려 투영하고, 산 음영이 비치도록 조금 투명하게 칠한다.
     * 고른 지역 색이 마우스 아래 색보다 먼저다. 흐린 배경 지역은 마우스를 올리면 보통 지역 색이 된다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintHighlights(Graphics2D g2) {
        Camera cam = camera();
        g2.setStroke(THIN);
        for (MapRegion r : new MapRegion[] {hover, selected}) {
            if (r == null || !layers.layer(view.level()).contains(r)) {
                continue;
            }
            boolean context = isContext(r);
            Color fill = r.sameAs(selected) ? REGION_SELECTED : context ? REGION_FILL : REGION_HOVER;
            g2.setColor(new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), HIGHLIGHT_ALPHA));
            g2.fill(projectShape(cam, r.shape(), false));
            g2.setColor(context ? CONTEXT_STROKE : REGION_STROKE);
            g2.draw(projectShape(cam, r.shape(), true));
        }
        MapRegion focused = focusedRegion();
        if (focused != null) {
            g2.setColor(FOCUS);
            g2.setStroke(FOCUS_RING);
            g2.draw(projectShape(cam, focused.shape(), true));
        }
    }

    /**
     * 지역 경계를 모형 겉면에 올려 화면에 투영한다. 경계의 각 마디를 모형 격자 칸의 절반보다 잘게 나눠 점마다 겉면 높이에 올리므로,
     * 선이 산을 가로질러 뚫거나 떠 있지 않고 겉면을 그대로 따라간다. 카메라 뒤로 가는 점은 건너뛴다.
     * 선({@code outline})으로 쓸 때는 산 뒤에 가려진 부분도 뺀다 (채우기는 이어진 도형이어야 하므로 빼지 않는다).
     *
     * @param cam     카메라
     * @param shape   지도 좌표의 도형
     * @param outline 선으로 그릴 것이면 true (가려진 부분을 끊음), 채울 것이면 false
     * @return 화면 좌표의 도형
     */
    private Shape projectShape(Camera cam, Shape shape, boolean outline) {
        SurfacePath path = new SurfacePath(cam, outline);
        double[] c = new double[6];
        for (PathIterator it = shape.getPathIterator(null); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> path.moveTo(c[0], c[1]);
                case PathIterator.SEG_CLOSE -> path.close();
                default -> path.lineTo(c[0], c[1]);
            }
        }
        return path.out;
    }

    /**
     * 지도 좌표의 경계를 모형 겉면 위 점들로 잘게 나눠 화면 좌표의 선으로 만든다 ({@link #projectShape}용).
     */
    private final class SurfacePath {
        private final Path2D out = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        private final Camera cam;
        private final boolean outline;
        private final double step = renderer.cellSize() / 2;
        private final double[] p = new double[3];
        private double startX;
        private double startY;
        private double lastX;
        private double lastY;
        /** 지금 선이 이어지고 있는지 (끊긴 뒤 다음 점은 moveTo로 시작) */
        private boolean open;

        /**
         * 투영 도구를 만든다.
         *
         * @param cam     카메라
         * @param outline 가려진 부분을 끊을지
         */
        SurfacePath(Camera cam, boolean outline) {
            this.cam = cam;
            this.outline = outline;
        }

        /**
         * 새 고리를 시작한다.
         *
         * @param x 지도 좌표 x
         * @param y 지도 좌표 y
         */
        void moveTo(double x, double y) {
            startX = x;
            startY = y;
            lastX = x;
            lastY = y;
            open = false;
            point(x, y);
        }

        /**
         * 마지막 점에서 (x, y)까지 잘게 나눠 잇는다.
         *
         * @param x 지도 좌표 x
         * @param y 지도 좌표 y
         */
        void lineTo(double x, double y) {
            int n = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x - lastX), Math.abs(y - lastY)) / step));
            for (int i = 1; i <= n; i++) {
                double f = (double) i / n;
                point(lastX + (x - lastX) * f, lastY + (y - lastY) * f);
            }
            lastX = x;
            lastY = y;
        }

        /**
         * 고리를 닫는다: 첫 점까지 잇고, 채우기용이면 도형의 고리도 닫는다.
         */
        void close() {
            lineTo(startX, startY);
            if (!outline && open) {
                out.closePath();
            }
            open = false;
        }

        /**
         * 겉면 위의 점 하나를 투영해 선에 더한다. 카메라 뒤이거나 (선일 때) 산 뒤에 가려졌으면 선을 끊는다.
         *
         * @param x 지도 좌표 x
         * @param y 지도 좌표 y
         */
        private void point(double x, double y) {
            boolean shown = cam.project(x, y, renderer.surfaceHeight(x, y), p)
                    && (!outline || renderer.visible(p[0], p[1], p[2]));
            if (!shown) {
                open = false;
            } else if (open) {
                out.lineTo(p[0], p[1]);
            } else {
                out.moveTo(p[0], p[1]);
                open = true;
            }
        }
    }

    /**
     * 들어간 지역들의 이름 글씨 이미지를 미리 만든다. 단계나 화면 배율이 바뀔 때만 부른다.
     *
     * @param regions 들어간 지역들
     * @return 이름 글씨 목록
     */
    private List<Label> makeLabels(List<MapRegion> regions) {
        Font font = getFont().deriveFont(Font.PLAIN, 12f);
        FontRenderContext frc = new FontRenderContext(null, true, true);
        List<Label> list = new ArrayList<>();
        for (MapRegion r : regions) {
            GlyphVector gv = font.createGlyphVector(frc, RegionDirectory.shortName(r.name()));
            Rectangle2D box = gv.getLogicalBounds();
            Shape outline = gv.getOutline((float) -box.getCenterX(), (float) -box.getCenterY());
            list.add(new Label(r, labelSprite(outline, box.getWidth(), box.getHeight()), box.getWidth(), box.getHeight()));
        }
        labelScale = deviceScale;
        labelKey = null;   // 글씨가 바뀌었으니 자리를 다시 정한다
        return list;
    }

    /**
     * 글씨 하나를 흰 테두리와 함께 투명 이미지에 그린다 (화면 배율만큼 크게 그려 레티나에서도 선명하다).
     *
     * @param outline 가운데가 (0, 0)인 글씨 모양
     * @param w       글씨 너비
     * @param h       글씨 높이
     * @return 글씨 이미지
     */
    private BufferedImage labelSprite(Shape outline, double w, double h) {
        int pw = (int) Math.ceil((w + LABEL_PAD * 2) * deviceScale);
        int ph = (int) Math.ceil((h + LABEL_PAD * 2) * deviceScale);
        BufferedImage sprite = compatibleImage(pw, ph, Transparency.TRANSLUCENT);
        Graphics2D g = sprite.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(deviceScale, deviceScale);
            g.translate(pw / deviceScale / 2, ph / deviceScale / 2);
            g.setStroke(LABEL_HALO);
            g.setColor(Color.WHITE);
            g.draw(outline);
            g.setColor(LABEL);
            g.fill(outline);
        } finally {
            g.dispose();
        }
        return sprite;
    }

    /**
     * 들어간 지역마다 짧은 이름을 지형 위 자리에 적는다. 글씨 크기는 확대해도 그대로이고, 겹치면 가까운 빈자리로 옮기거나 숨긴다.
     * 자리는 카메라가 바뀔 때만 다시 정하고, 글씨는 미리 만든 이미지를 붙인다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintLabels(Graphics2D g2) {
        double[] key = {k, tx, ty, pitch, bearing, getWidth(), getHeight()};
        if (!Arrays.equals(key, labelKey)) {
            placeLabels();
            labelKey = key;
        }
        for (int i = 0; i < labelBoxes.size(); i++) {
            LabelPlacer.Box b = labelBoxes.get(i);
            double x = b.x;
            double y = b.y;
            if (b.hidden || x < -b.w || y < -b.h || x > getWidth() + b.w || y > getHeight() + b.h) {
                continue;
            }
            BufferedImage sprite = labels.get(i).sprite();
            double sw = sprite.getWidth() / deviceScale;
            double sh = sprite.getHeight() / deviceScale;
            g2.drawImage(sprite, (int) Math.round(x - sw / 2), (int) Math.round(y - sh / 2),
                    (int) Math.round(sw), (int) Math.round(sh), null);
        }
    }

    /**
     * 지금 카메라로 이름 자리를 정한다. 이름 기준점을 지형 높이에 올려 투영한 뒤 겹침을 푼다. 카메라 뒤에 있는 이름은 숨긴다.
     */
    private void placeLabels() {
        List<LabelPlacer.Box> boxes = new ArrayList<>();
        for (Label label : labels) {
            Point2D p = toScreen(label.region().label());
            LabelPlacer.Box box = new LabelPlacer.Box(p == null ? -1e6 : p.getX(), p == null ? -1e6 : p.getY(),
                    label.w(), label.h());
            boxes.add(box);
        }
        LabelPlacer.place(boxes);
        labelBoxes = boxes;
    }

    /**
     * 마우스 아래 지역(없으면 키보드로 고른 지역)의 이름을 툴팁으로 띄운다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintTooltip(Graphics2D g2) {
        MapRegion region = hover;
        Point2D at = mouse;
        if (region == null || at == null) {
            region = focusedRegion();
            at = region == null ? null : toScreen(region.label());   // 카메라 뒤이면 null
        }
        if (region == null || at == null) {
            tooltipBounds = null;
            return;
        }
        g2.setFont(getFont().deriveFont(13f));
        FontMetrics fm = g2.getFontMetrics();
        Rectangle box = tooltipRect(at, fm.stringWidth(region.name()) + 16, fm.getHeight() + 6);
        tooltipBounds = new Rectangle(box.x - 1, box.y - 1, box.width + 2, box.height + 2);
        g2.setColor(TOOLTIP_BG);
        g2.fill(new RoundRectangle2D.Double(box.x, box.y, box.width, box.height, 8, 8));
        g2.setColor(Color.WHITE);
        g2.drawString(region.name(), box.x + 8, box.y + 3 + fm.getAscent());
    }

    /**
     * 툴팁 상자 자리를 정한다. 기준점의 오른쪽 아래에 두고, 패널 밖으로 나가지 않게 한다.
     *
     * @param at 기준점 (마우스 위치 또는 지역 이름 자리)
     * @param w  상자 너비
     * @param h  상자 높이
     * @return 상자 자리
     */
    private Rectangle tooltipRect(Point2D at, int w, int h) {
        int x = (int) Math.min(at.getX() + 12, getWidth() - w - 4);
        int y = (int) Math.min(at.getY() + 12, getHeight() - h - 4);
        return new Rectangle(x, y, w, h);
    }

    /**
     * 지도 왼쪽 아래에 조작 안내를 두 줄(마우스, 키보드)로 적는다.
     *
     * @param g2 그래픽 컨텍스트
     */
    private void paintHint(Graphics2D g2) {
        g2.setFont(getFont().deriveFont(12f));
        FontMetrics fm = g2.getFontMetrics();
        int w = 0;
        for (String line : HINT) {
            w = Math.max(w, fm.stringWidth(line) + 12);
        }
        int h = fm.getHeight() * HINT.length + 4;
        int y = getHeight() - h - 8;
        g2.setColor(HINT_BG);
        g2.fill(new RoundRectangle2D.Double(12, y, w, h, 8, 8));
        g2.setColor(MUTED);
        for (int i = 0; i < HINT.length; i++) {
            g2.drawString(HINT[i], 18, y + 2 + fm.getAscent() + i * fm.getHeight());
        }
    }

    /**
     * 키보드로 고른 지역을 돌려준다.
     *
     * @return 지역, 지도에 초점이 없거나 고른 지역이 없으면 null
     */
    private MapRegion focusedRegion() {
        return hasFocus() && focusIndex >= 0 && focusIndex < current.size() ? current.get(focusIndex) : null;
    }
}
