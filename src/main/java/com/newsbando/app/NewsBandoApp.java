package com.newsbando.app;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;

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
     * FlatLaf 테마를 켜고 한반도 아이콘을 그린 뒤(화면 스레드 밖), 화면 스레드(EDT)에서 창을 연다.
     * 아이콘을 그리지 못하면 기본 아이콘으로 연다.
     *
     * @param args 쓰지 않음
     */
    public static void main(String[] args) {
        System.setProperty("apple.awt.application.name", "뉴스반도");
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 8);
        UIManager.put("Button.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        List<BufferedImage> icons = List.of();
        try {
            icons = AppIcon.load();
        } catch (IOException | RuntimeException e) {
            System.err.println("앱 아이콘을 그리지 못했습니다: " + e);
        }
        List<BufferedImage> windowIcons = icons;
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            frame.setIconImages(windowIcons);
            frame.setVisible(true);
        });
    }
}
