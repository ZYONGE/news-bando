package com.newsbando.map;

import com.apple.eawt.event.GestureAdapter;
import com.apple.eawt.event.GestureUtilities;
import com.apple.eawt.event.MagnificationEvent;

/**
 * macOS 트랙패드 핀치 (D-034, D-035, <b>java-swing-mac 브랜치 전용</b>). 조작은 Google 지도 표준을 따른다 (D-035).
 * <ul>
 *   <li>두 손가락 스크롤 = 확대·축소 (마우스 휠과 같음, {@link MapPanel}의 휠 처리)</li>
 *   <li>핀치 = 확대·축소 (Google 문서에 적혀 있지 않으나 스크롤 확대와 같은 일을 함)</li>
 *   <li>기울이기·돌리기 = Shift + 끌기, Shift + 화살표 (Google 문서의 데스크톱 방식. 트랙패드에서도 같음)</li>
 * </ul>
 * 핀치는 JDK의 macOS 전용 API {@code com.apple.eawt.event}를 쓴다. 이 패키지는 모듈 밖에 공개되지 않아
 * 빌드와 실행에 {@code --add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED}가 필요하다
 * (pom.xml의 컴파일 옵션, 실행 JAR의 {@code Add-Exports}, 배포 스크립트의 실행 옵션).
 */
final class TrackpadGestures {

    /**
     * 객체를 만들지 않는다. 정적 메소드만 쓴다.
     */
    private TrackpadGestures() {
    }

    /**
     * 지도 패널에 핀치 제스처를 연결한다.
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
        });
    }
}
