package com.newsbando.app;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;

/**
 * 뉴스반도 프로그램 시작점.
 */
public final class NewsBandoApp {

    /**
     * 객체를 만들지 않는다.
     */
    private NewsBandoApp() {
    }

    /**
     * FlatLaf 테마를 켜고, 화면 스레드(EDT)에서 창을 연다.
     *
     * @param args 쓰지 않음
     */
    public static void main(String[] args) {
        System.setProperty("apple.awt.application.name", "뉴스반도");
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 8);
        UIManager.put("Button.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}
