package com.skidorientering.views;

import javax.swing.JComponent;
import javax.swing.JFrame;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;

/**
 * Colors, fonts and drawing helpers shared by the menu screens.
 */
final class Theme {
    static final Color BACKGROUND = new Color(235, 243, 250);
    static final Color CARD = Color.WHITE;
    static final Color TITLE = new Color(20, 60, 110);
    static final Color ACCENT = new Color(30, 110, 200);
    static final Color ACCENT_DARK = new Color(20, 85, 160);
    static final Color HOVER = new Color(222, 235, 250);
    static final Color BORDER = new Color(195, 212, 230);
    static final Color MUTED = new Color(110, 125, 140);
    static final Color DISABLED = new Color(242, 244, 247);
    static final int ARC = 16;

    private Theme() {
    }

    /**
     * Makes the window cover the whole screen, without a frame. Call before the window is shown, and show it
     * with {@link #showFullScreen}.
     */
    static void fillScreen(JFrame frame) {
        frame.setUndecorated(true);
        frame.setBounds(screen().getDefaultConfiguration().getBounds());
    }

    /**
     * Shows the window in full screen: the Dock and the menu bar are hidden. Each screen of the game is its own
     * window, and the newest one takes over the screen.
     */
    static void showFullScreen(JFrame frame) {
        GraphicsDevice screen = screen();
        if (screen.isFullScreenSupported()) {
            screen.setFullScreenWindow(frame);
        } else {
            frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
            frame.setVisible(true);
        }
        frame.toFront();
        frame.requestFocus();
    }

    /**
     * Leaves full screen, so another app (such as System Settings) can be seen; the window stays as it is.
     * Back with {@link #showFullScreen}.
     */
    static void leaveFullScreen(JFrame frame) {
        GraphicsDevice screen = screen();
        if (screen.getFullScreenWindow() == frame) {
            screen.setFullScreenWindow(null);
        }
    }

    private static GraphicsDevice screen() {
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
    }

    static Font font(int style, int size) {
        return new Font(Font.SANS_SERIF, style, size);
    }

    /**
     * Fills the component with a rounded rectangle and draws its outline.
     */
    static void paintRounded(Graphics g, JComponent c, Color fill, Color border) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(fill);
        g2.fillRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, ARC, ARC);
        g2.setColor(border);
        g2.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1, ARC, ARC);
        g2.dispose();
    }
}
