package com.skidorientering.views;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JToggleButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;

/**
 * Rounded buttons used in the menus. Option buttons can be selected and turn blue;
 * action buttons are ordinary push buttons.
 */
final class OptionButton {
    private OptionButton() {
    }

    /**
     * Creates a selectable option, for example a class or a course.
     * @param text the text, may be HTML
     */
    static JToggleButton option(String text) {
        JToggleButton button = new JToggleButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Color fill;
                Color border;
                if (!isEnabled()) {
                    fill = Theme.DISABLED;
                    border = Theme.DISABLED;
                } else if (isSelected()) {
                    fill = Theme.ACCENT;
                    border = Theme.ACCENT_DARK;
                } else if (getModel().isRollover()) {
                    fill = Theme.HOVER;
                    border = Theme.ACCENT;
                } else {
                    fill = Theme.CARD;
                    border = Theme.BORDER;
                }
                Theme.paintRounded(g, this, fill, border);
                super.paintComponent(g);
            }
        };
        button.addItemListener(e -> updateForeground(button));
        style(button, Font.PLAIN, 15);
        updateForeground(button);
        return button;
    }

    /**
     * Creates a push button.
     * @param text the text
     * @param primary true for the blue main action of a screen, false for a light secondary button
     */
    static JButton action(String text, boolean primary) {
        JButton button = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Color fill;
                if (!isEnabled()) {
                    fill = Theme.DISABLED;
                } else if (primary) {
                    fill = getModel().isRollover() ? Theme.ACCENT_DARK : Theme.ACCENT;
                } else {
                    fill = getModel().isRollover() ? Theme.HOVER : Theme.CARD;
                }
                Theme.paintRounded(g, this, fill, primary && isEnabled() ? Theme.ACCENT_DARK : Theme.BORDER);
                super.paintComponent(g);
            }
        };
        style(button, Font.BOLD, primary ? 18 : 14);
        button.setForeground(primary ? Color.WHITE : Theme.TITLE);
        return button;
    }

    private static void style(AbstractButton button, int fontStyle, int size) {
        button.setFont(Theme.font(fontStyle, size));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setRolloverEnabled(true);
        button.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private static void updateForeground(AbstractButton button) {
        button.setForeground(button.isSelected() ? Color.WHITE : Theme.TITLE);
    }
}
