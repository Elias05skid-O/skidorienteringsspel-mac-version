package com.skidorientering.views;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;

/**
 * A small window shown while the game is busy, for example checking the courses the first time.
 */
public final class LoadingView {
    private final JFrame frame;
    private final JLabel progressText = new JLabel(" ");
    private final JProgressBar bar = new JProgressBar();

    /**
     * Creates the window.
     * @param title what the game is doing, for example "Läser in banorna"
     */
    public LoadingView(String title) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("LoadingView must be created on the event dispatch thread");
        }
        JLabel heading = new JLabel(title + " …");
        heading.setFont(Theme.font(Font.BOLD, 20));
        heading.setForeground(Theme.TITLE);
        progressText.setFont(Theme.font(Font.PLAIN, 14));
        progressText.setForeground(Theme.MUTED);
        bar.setIndeterminate(true);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 12));

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(Theme.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(24, 28, 28, 28));
        for (Component c : new Component[]{heading, progressText, bar}) {
            ((JComponent) c).setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        content.add(heading);
        content.add(Box.createVerticalStrut(6));
        content.add(progressText);
        content.add(Box.createVerticalStrut(14));
        content.add(bar);

        frame = new JFrame("Elias skidorienteringsspel");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        // As large as the other screens, with the text in the middle, so the window does not jump in size.
        JPanel middle = new JPanel(new GridBagLayout());
        middle.setBackground(Theme.BACKGROUND);
        content.setPreferredSize(new Dimension(440, 150));
        middle.add(content);
        frame.setContentPane(middle);
        frame.setSize(440, 170);
        Theme.fillScreen(frame);
    }

    /**
     * @param done how many steps are done
     * @param total how many steps there are
     * @param text what is done, for example "3 av 12 banor kontrollerade"
     */
    public void setProgress(int done, int total, String text) {
        bar.setIndeterminate(false);
        bar.setMaximum(Math.max(1, total));
        bar.setValue(done);
        progressText.setText(text);
    }

    /**
     * @param text what is being loaded, shown under the heading while the bar keeps running
     */
    public void setText(String text) {
        progressText.setText(text);
    }

    /** Shows the window. */
    public void show() {
        Theme.showFullScreen(frame);
    }

    /** Closes the window. */
    public void close() {
        frame.dispose();
    }
}
