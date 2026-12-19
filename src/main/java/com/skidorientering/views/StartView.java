package com.skidorientering.views;

import com.skidorientering.AppInfo;
import com.skidorientering.UpdateCheck;
import com.skidorientering.models.GameMode;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

/**
 * The welcome screen shown when the game starts, where the player picks how to play.
 */
public class StartView {
    private static final int WIDTH = 600;
    private static final int HEIGHT = 420;
    private static final Dimension BUTTON_SIZE = new Dimension(460, 92);
    private static final Color BACKGROUND = Theme.BACKGROUND;
    private static final Color TITLE_COLOR = Theme.TITLE;

    private final JFrame frame;
    private final Consumer<GameMode> onModeSelected;

    /**
     * Creates the welcome screen.
     * @param onModeSelected called with the chosen mode after the window has closed
     */
    public StartView(Consumer<GameMode> onModeSelected) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("StartView must be created on the event dispatch thread");
        }
        this.onModeSelected = onModeSelected;
        frame = new JFrame("Elias skidorienteringsspel");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(createContent());
        frame.setSize(WIDTH, HEIGHT);
        frame.setMinimumSize(new Dimension(WIDTH, HEIGHT));
        Theme.fillScreen(frame);
    }

    /**
     * Shows the welcome screen.
     */
    public void show() {
        Theme.showFullScreen(frame);
    }

    private JPanel createContent() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(BACKGROUND);
        panel.setBorder(BorderFactory.createEmptyBorder(40, 40, 40, 40));

        JLabel welcome = new JLabel("Välkommen till");
        welcome.setFont(Theme.font(Font.PLAIN, 32));
        welcome.setForeground(TITLE_COLOR);

        JLabel title = new JLabel("Elias skidorienteringsspel");
        title.setFont(Theme.font(Font.BOLD, 64));
        title.setForeground(TITLE_COLOR);

        JLabel question = new JLabel("Hur vill du spela?");
        question.setFont(Theme.font(Font.PLAIN, 24));
        question.setForeground(TITLE_COLOR);

        JButton gameButton = createButton("Spela som spel", GameMode.KEYBOARD);
        JButton skiErgButton = createButton("Spela via SkiErg", GameMode.SKIERG);

        // The game fills the screen and has no close button, so it is closed here (or with Esc).
        JButton quit = OptionButton.action("Avsluta", false);
        quit.setFont(Theme.font(Font.BOLD, 18));
        Dimension quitSize = new Dimension(200, 50);
        quit.setPreferredSize(quitSize);
        quit.setMaximumSize(quitSize);
        quit.addActionListener(e -> System.exit(0));
        panel.registerKeyboardAction(e -> System.exit(0), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        for (JComponent c : new JComponent[] {welcome, title, question, gameButton, skiErgButton, quit}) {
            c.setAlignmentX(Component.CENTER_ALIGNMENT);
        }

        // Glue above and below keeps everything in the middle of the screen, however large it is.
        panel.add(Box.createVerticalGlue());
        panel.add(welcome);
        panel.add(Box.createVerticalStrut(6));
        panel.add(title);
        panel.add(Box.createVerticalStrut(70));
        panel.add(question);
        panel.add(Box.createVerticalStrut(24));
        panel.add(gameButton);
        panel.add(Box.createVerticalStrut(20));
        panel.add(skiErgButton);
        panel.add(Box.createVerticalStrut(50));
        panel.add(quit);
        panel.add(Box.createVerticalGlue());
        panel.add(createVersionRow());
        return panel;
    }

    /** The version, at the bottom of the screen, and a button when a newer version can be downloaded. */
    private JPanel createVersionRow() {
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
        row.setOpaque(false);
        row.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel version = new JLabel("Version " + AppInfo.version());
        version.setFont(Theme.font(Font.PLAIN, 13));
        version.setForeground(Theme.MUTED);
        version.setAlignmentX(Component.CENTER_ALIGNMENT);
        row.add(version);

        UpdateCheck.newerVersion().thenAccept(found -> found.ifPresent(update -> SwingUtilities.invokeLater(() -> {
            JButton download = OptionButton.action("Ny version " + update.version()
                    + " finns – ladda ner", true);
            download.setFont(Theme.font(Font.BOLD, 15));
            Dimension size = new Dimension(360, 42);
            download.setPreferredSize(size);
            download.setMaximumSize(size);
            download.setAlignmentX(Component.CENTER_ALIGNMENT);
            download.addActionListener(e -> openDownloadPage(update));
            row.add(Box.createVerticalStrut(8), 0);
            row.add(download, 0);
            row.revalidate();
            row.repaint();
        })));
        return row;
    }

    /**
     * Opens the page of the new version in the web browser. The game leaves full screen first, or the browser
     * would be hidden behind it.
     */
    private void openDownloadPage(UpdateCheck.Update update) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            return;
        }
        GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().setFullScreenWindow(null);
        frame.setExtendedState(JFrame.ICONIFIED);
        try {
            Desktop.getDesktop().browse(update.page());
        } catch (java.io.IOException | UnsupportedOperationException e) {
            System.err.println("Kunde inte öppna " + update.page() + ": " + e.getMessage());
        }
    }

    private JButton createButton(String text, GameMode mode) {
        JButton button = OptionButton.action(text, true);
        button.setFont(Theme.font(Font.BOLD, 26));
        button.setPreferredSize(BUTTON_SIZE);
        button.setMaximumSize(BUTTON_SIZE);
        button.addActionListener(e -> {
            onModeSelected.accept(mode);
            frame.dispose();
        });
        return button;
    }
}
