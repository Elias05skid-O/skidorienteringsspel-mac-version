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
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * The window of a race with several players: the screen split into one part per player (side by side for
 * two, two by two for three or four) and a bar at the top with the standings.
 */
public final class MultiplayerView {
    /** What the keyboard and mouse ask for, besides the game controllers. */
    public interface Input {
        /** Escape or the menu button: open or close the menu. */
        void menuRequested();

        /**
         * Up or down in the menu.
         * @param step -1 for up, 1 for down
         */
        void menuMoved(int step);

        /**
         * An option was chosen in the menu.
         * @param index the option, or -1 for the highlighted one
         */
        void menuChosen(int index);

        /** The space bar or Enter outside the menu: as a button press on a controller. */
        void startRequested();
    }

    private final JFrame frame;
    private final JLabel standings = new JLabel();
    private final MenuLayer menu = new MenuLayer();
    private final Input input;

    /**
     * Creates the window.
     * @param title the course name
     * @param subtitle the date and other details
     * @param parts each player's part, see {@link RaceView#getComponent()}
     * @param buttonHelp what the controller buttons do, shown in the empty part with three players
     * @param input receives what the keyboard and mouse ask for
     */
    public MultiplayerView(String title, String subtitle, List<JComponent> parts, String buttonHelp,
                           Input input) {
        this.input = input;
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

        JButton back = OptionButton.action("☰ Meny", false);
        back.setFocusable(false);
        back.addActionListener(e -> input.menuRequested());

        JPanel header = new JPanel(new BorderLayout(20, 0));
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        header.add(texts, BorderLayout.WEST);
        header.add(standings, BorderLayout.CENTER);
        header.add(back, BorderLayout.EAST);

        int count = parts.size();
        // One part per player: side by side for two, then two rows of two, three or four.
        int columns = count == 1 ? 1 : count <= 4 ? 2 : count <= 6 ? 3 : 4;
        int rows = count <= 2 ? 1 : 2;
        JPanel grid = new JPanel(new GridLayout(rows, columns, 4, 4));
        grid.setBackground(Theme.TITLE);
        parts.forEach(grid::add);
        // A place left over shows how the controller works.
        if (rows * columns > count) {
            grid.add(createHelpPart(buttonHelp));
        }

        JPanel content = new JPanel(new BorderLayout());
        content.add(header, BorderLayout.NORTH);
        content.add(grid, BorderLayout.CENTER);
        key(content, KeyEvent.VK_ESCAPE, input::menuRequested);
        key(content, KeyEvent.VK_UP, () -> input.menuMoved(-1));
        key(content, KeyEvent.VK_DOWN, () -> input.menuMoved(1));
        key(content, KeyEvent.VK_ENTER, () -> {
            if (menu.isVisible()) {
                input.menuChosen(-1);
            } else {
                input.startRequested();
            }
        });
        key(content, KeyEvent.VK_SPACE, () -> {
            if (!menu.isVisible()) {
                input.startRequested();
            }
        });
        frame.setContentPane(content);
        frame.setGlassPane(menu);
        frame.setSize(1400, 900);
        Theme.fillScreen(frame);
    }

    private static void key(JComponent on, int keyCode, Runnable action) {
        on.registerKeyboardAction(e -> action.run(), KeyStroke.getKeyStroke(keyCode, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    /**
     * Shows the menu over the race, or updates it.
     * @param title the heading, such as "Meny"
     * @param options the options, from the top
     * @param selected the highlighted option
     * @param hint a line below the options, such as which buttons to use
     */
    public void showMenu(String title, List<String> options, int selected, String hint) {
        menu.show(title, options, selected, hint);
    }

    /**
     * Hides the menu.
     */
    public void hideMenu() {
        menu.setVisible(false);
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

    /** The menu: a card in the middle over a darkened race; an option can also be clicked. */
    private final class MenuLayer extends JComponent {
        private static final int CARD_WIDTH = 460;
        private static final int ROW = 58;
        private String title = "";
        private List<String> options = List.of();
        private int selected;
        private String hint = "";
        private final List<Rectangle> rows = new ArrayList<>();

        MenuLayer() {
            setVisible(false);
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    for (int i = 0; i < rows.size(); i++) {
                        if (rows.get(i).contains(e.getPoint())) {
                            input.menuChosen(i);
                            return;
                        }
                    }
                }
            };
            // Also takes the clicks outside the card, so nothing under the menu reacts.
            addMouseListener(mouse);
        }

        void show(String newTitle, List<String> newOptions, int newSelected, String newHint) {
            title = newTitle;
            options = List.copyOf(newOptions);
            selected = newSelected;
            hint = newHint;
            setVisible(true);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new Color(10, 25, 45, 150));
            g2.fillRect(0, 0, getWidth(), getHeight());
            int height = 90 + options.size() * (ROW + 10) + 40;
            int x = (getWidth() - CARD_WIDTH) / 2;
            int y = (getHeight() - height) / 2;
            g2.setColor(Theme.BACKGROUND);
            g2.fillRoundRect(x, y, CARD_WIDTH, height, 24, 24);
            g2.setColor(Theme.TITLE);
            g2.setFont(Theme.font(Font.BOLD, 30));
            g2.drawString(title, x + (CARD_WIDTH - g2.getFontMetrics().stringWidth(title)) / 2, y + 52);
            rows.clear();
            g2.setFont(Theme.font(Font.BOLD, 20));
            for (int i = 0; i < options.size(); i++) {
                Rectangle row = new Rectangle(x + 30, y + 80 + i * (ROW + 10), CARD_WIDTH - 60, ROW);
                rows.add(row);
                boolean on = i == selected;
                g2.setColor(on ? Theme.ACCENT : Theme.CARD);
                g2.fillRoundRect(row.x, row.y, row.width, row.height, 14, 14);
                g2.setColor(on ? Theme.ACCENT_DARK : Theme.BORDER);
                g2.drawRoundRect(row.x, row.y, row.width, row.height, 14, 14);
                g2.setColor(on ? Color.WHITE : Theme.TITLE);
                String text = options.get(i);
                g2.drawString(text, row.x + (row.width - g2.getFontMetrics().stringWidth(text)) / 2,
                        row.y + (row.height + g2.getFontMetrics().getAscent()) / 2 - 3);
            }
            g2.setFont(Theme.font(Font.PLAIN, 14));
            g2.setColor(Theme.MUTED);
            g2.drawString(hint, x + (CARD_WIDTH - g2.getFontMetrics().stringWidth(hint)) / 2, y + height - 22);
            g2.dispose();
        }
    }

    /**
     * @param color a colour
     * @return it as an HTML colour, such as "#1e6ec8"
     */
    public static String html(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
