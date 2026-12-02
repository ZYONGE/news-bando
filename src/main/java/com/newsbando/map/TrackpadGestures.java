package com.newsbando.map;

import java.awt.event.MouseWheelEvent;

import com.apple.eawt.event.GestureAdapter;
import com.apple.eawt.event.GestureUtilities;
import com.apple.eawt.event.MagnificationEvent;
import com.apple.eawt.event.RotationEvent;

/**
 * macOS 트랙패드 조작 (D-034, <b>java-swing-mac 브랜치 전용</b>). Apple 지도와 같게 한다.
 * <ul>
 *   <li>핀치 = 확대·축소 (손가락 사이 거리만큼)</li>
 *   <li>두 손가락 회전 = 지도 돌리기 (손가락을 돌린 만큼 지도가 따라 돈다)</li>
 *   <li>두 손가락 스크롤 = 지도 이동 (손가락을 따라 지도가 움직인다). 마우스 휠은 그대로 확대·축소</li>
 * </ul>
 * 핀치·회전은 JDK의 macOS 전용 API {@code com.apple.eawt.event}를 쓴다. 이 패키지는 모듈 밖에 공개되지 않아
 * 빌드와 실행에 {@code --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED}가 필요하다
 * (pom.xml의 컴파일 옵션, 실행 JAR의 {@code Add-Exports}, 배포 스크립트의 실행 옵션).
 */
final class TrackpadGestures {

    /** 두 손가락 스크롤 한 단위당 지도가 움직이는 거리 (화면 px) */
    private static final double SCROLL_PX = 12;

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private TrackpadGestures() {
    }

    /**
     * 지도 패널에 핀치·회전 제스처를 연결한다.
     *
     * @param panel 지도 패널
     */
    static void install(MapPanel panel) {
        GestureUtilities.addGestureListenerTo(panel, new GestureAdapter() {
            /**
             * 핀치: 손가락 사이가 벌어지면 확대, 좁혀지면 축소한다.
             *
             * @param e 핀치 이벤트 (getMagnification: 이번에 바뀐 비율, 예 0.02)
             */
            @Override
            public void magnify(MagnificationEvent e) {
                panel.pinchZoom(1 + e.getMagnification());
            }

            /**
             * 두 손가락 회전: 손가락을 돌린 방향으로 지도를 돌린다.
             *
             * @param e 회전 이벤트 (getRotation: 이번에 돈 각도, 반시계 방향이 +)
             */
            @Override
            public void rotate(RotationEvent e) {
                panel.twist(Math.toRadians(e.getRotation()));
            }
        });
    }

    /**
     * 휠 이벤트가 트랙패드 두 손가락 스크롤인지 알려 준다. 트랙패드(와 Magic Mouse)는 스크롤 양이 소수로 잘게 오고,
     * 보통 마우스 휠은 정수 칸으로 온다. 가로 스크롤(macOS는 Shift가 눌린 휠로 보냄)도 소수로 온다.
     *
     * @param e 휠 이벤트
     * @return 트랙패드 스크롤이면 true
     */
    static boolean isTrackpadScroll(MouseWheelEvent e) {
        double r = e.getPreciseWheelRotation();
        return r != Math.rint(r);
    }

    /**
     * 트랙패드 스크롤로 지도를 옮길 거리를 구한다. 손가락을 따라 지도가 움직인다 (macOS 스크롤 방향 설정을 그대로 따름).
     *
     * @param e 휠 이벤트
     * @return {가로 px, 세로 px}
     */
    static double[] scrollPan(MouseWheelEvent e) {
        double d = -e.getPreciseWheelRotation() * SCROLL_PX;
        return e.isShiftDown() ? new double[] {d, 0} : new double[] {0, d};
    }
}
