package com.newsbando.app;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.sql.SQLException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JTextArea;

import com.newsbando.db.Database;

/**
 * 시작할 때 보이는 불러오기 화면: 진행 막대, 지금 하는 일, 실패하면 이유와 "다시 시도" 버튼.
 */
public class LoadingPanel extends JPanel {

    private static final Color MUTED = new Color(0x7a7266);

    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel status = new JLabel(" ");
    private final JTextArea error = new JTextArea(6, 50);
    private final JButton retry = new JButton("다시 시도");

    /**
     * 불러오기 화면을 만든다.
     *
     * @param onRetry "다시 시도"를 누르면 할 일
     */
    public LoadingPanel(Runnable onRetry) {
        super(new GridBagLayout());   // 가운데 정렬

        JLabel title = new JLabel("뉴스반도");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
        JLabel subtitle = new JLabel("지도에서 지역을 골라 그 지역의 뉴스 헤드라인을 봅니다");
        subtitle.setForeground(MUTED);
        progress.setStringPainted(true);
        progress.setPreferredSize(new Dimension(420, 22));
        progress.setMaximumSize(new Dimension(420, 22));
        status.setForeground(MUTED);
        error.setEditable(false);
        error.setLineWrap(true);
        error.setWrapStyleWord(true);
        error.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        error.setForeground(new Color(0xb3261e));
        error.setMaximumSize(new Dimension(560, 200));
        retry.addActionListener(e -> onRetry.run());

        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        for (Component c : new Component[] {title, Box.createVerticalStrut(6), subtitle, Box.createVerticalStrut(24),
                progress, Box.createVerticalStrut(8), status, Box.createVerticalStrut(12), error,
                Box.createVerticalStrut(8), retry}) {
            ((JComponent) c).setAlignmentX(CENTER_ALIGNMENT);
            box.add(c);
        }
        add(box);
        reset();
    }

    /**
     * 처음 상태(진행률 0, 오류 숨김)로 되돌린다.
     */
    public void reset() {
        progress.setValue(0);
        status.setText("준비하는 중…");
        error.setVisible(false);
        retry.setVisible(false);
    }

    /**
     * 진행률을 바꾼다.
     *
     * @param value 0~100
     */
    public void setProgress(int value) {
        progress.setValue(value);
    }

    /**
     * 지금 하는 일을 적는다.
     *
     * @param message 안내 문구
     */
    public void showStep(String message) {
        status.setText(message);
    }

    /**
     * 실패 이유와 해결 방법을 보여 주고 "다시 시도" 버튼을 띄운다.
     *
     * @param cause 실패 이유
     */
    public void showError(Throwable cause) {
        status.setText("시작하지 못했습니다.");
        error.setText(describe(cause));
        error.setVisible(true);
        retry.setVisible(true);
        revalidate();
    }

    /**
     * 실패 이유를 사용자가 고칠 수 있는 설명으로 바꾼다.
     *
     * @param cause 실패 이유
     * @return 설명
     */
    private static String describe(Throwable cause) {
        if (cause instanceof SQLException e) {
            if ("90020".equals(e.getSQLState())) {   // H2: DB 파일이 다른 프로그램에서 열려 있음
                return "뉴스반도가 이미 실행 중입니다. 다른 뉴스반도 창을 닫고 \"다시 시도\"를 누르세요.";
            }
            return "내장 DB 작업 중 오류가 났습니다. 계속되면 프로그램을 닫고 " + Database.FOLDER
                    + " 폴더를 지운 뒤 다시 실행하세요 (다음 실행 때 새로 만듭니다).\n\n" + e.getMessage();
        }
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }
}
