package com.skidorientering.views;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * The window of a race with several players: the screen split into one part per player (side by side for
 * two, two by two for three or four) and a bar at the top with the standings.
 */
public final class MultiplayerView {
    private final JFrame frame;
    private final JLabel standings = new JLabel();

    /**
     * Creates the window.
     * @param title the course name
     * @param subtitle the date and other details
     * @param parts each player's part, see {@link RaceView#getComponent()}
     * @param buttonHelp what the controller buttons do, shown in the empty part with three players
     * @param onBack called when the players want to stop the race
     */
    public MultiplayerView(String title, String subtitle, List<JComponent> parts, String buttonHelp,
                           Runnable onBack) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("MultiplayerView must be created on the event dispatch thread");
        }
        frame = new JFrame("Elias skidorienteringsspel – " + title);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(Theme.font(Font.BOLD, 18));
        titleLabel.setForeground(Theme.TITLE);
        JLabel subtitleLabel = new JLabel(subtitle);
        subtitleLabel.setFont(Theme.font(Font.PLAIN, 12));
        subtitleLabel.setForeground(Theme.MUTED);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(titleLabel);
        texts.add(Box.createVerticalStrut(2));
        texts.add(subtitleLabel);

        standings.setFont(Theme.font(Font.PLAIN, 15));
        standings.setHorizontalAlignment(SwingConstants.CENTER);

        JButton back = OptionButton.action("← Avsluta loppet", false);
        back.setFocusable(false);
        back.addActionListener(e -> onBack.run());

        JPanel header = new JPanel(new BorderLayout(20, 0));
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        header.add(texts, BorderLayout.WEST);
        header.add(standings, BorderLayout.CENTER);
        header.add(back, BorderLayout.EAST);

        int count = parts.size();
        int columns = count == 1 ? 1 : 2;
        int rows = count <= 2 ? 1 : 2;
        JPanel grid = new JPanel(new GridLayout(rows, columns, 4, 4));
        grid.setBackground(Theme.TITLE);
        parts.forEach(grid::add);
        if (count == 3) {
            grid.add(createHelpPart(buttonHelp));
        }

        JPanel content = new JPanel(new BorderLayout());
        content.add(header, BorderLayout.NORTH);
        content.add(grid, BorderLayout.CENTER);
        content.registerKeyboardAction(e -> onBack.run(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        frame.setContentPane(content);
        frame.setSize(1400, 900);
        Theme.fillScreen(frame);
    }

    /** The fourth part with three players: what the buttons do. */
    private static JComponent createHelpPart(String buttonHelp) {
        JLabel text = new JLabel("<html><div style='width:420px'><b style='font-size:140%'>Kontrollen</b><br><br>"
                + buttonHelp + "</div></html>");
        text.setFont(Theme.font(Font.PLAIN, 16));
        text.setForeground(Theme.TITLE);
        text.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel part = new JPanel(new BorderLayout());
        part.setBackground(Theme.BACKGROUND);
        part.add(text, BorderLayout.CENTER);
        return part;
    }

    /**
     * Shows the standings at the top.
     * @param html the standings as HTML, with the players in their colours
     */
    public void setStandings(String html) {
        standings.setText("<html>" + html + "</html>");
    }

    /**
     * @return the window's content, for drawing it without showing it
     */
    public JComponent getContent() {
        return (JComponent) frame.getContentPane();
    }

    /**
     * Shows the window.
     */
    public void show() {
        Theme.showFullScreen(frame);
    }

    /**
     * Closes the window.
     */
    public void close() {
        frame.dispose();
    }

    /**
     * @param color a colour
     * @return it as an HTML colour, such as "#1e6ec8"
     */
    public static String html(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
