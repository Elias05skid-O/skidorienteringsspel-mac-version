package com.skidorientering.views;

import com.skidorientering.models.erg.ErgBluetooth;
import com.skidorientering.models.erg.ErgReading;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The window for connecting the SkiErg over Bluetooth, the way most devices connect: the game looks for
 * monitors nearby and lists them, and the player picks one. While connected it shows the speed, so the player
 * can pull and see that it works. If the Bluetooth support is missing, it offers to install it.
 *
 * <p>It is drawn inside the game's window, over a dimmed screen, and not as a window of its own: the game runs in
 * full screen, and on a Mac a separate window would end up hidden behind it while still blocking the game, so
 * the game would look frozen. Nothing slow runs on the event dispatch thread.</p>
 */
public final class ErgConnectView {
    private static final Color GOOD = new Color(30, 140, 70);
    private static final Color BAD = new Color(190, 40, 40);

    private final ErgBluetooth bluetooth = ErgBluetooth.get();
    private final JFrame owner;
    private final JPanel overlay;
    private final ComponentAdapter resize;
    private final JPanel body = new JPanel();
    private final Runnable listener = () -> SwingUtilities.invokeLater(this::refreshConnection);
    private final List<ErgBluetooth.Device> found = new ArrayList<>();
    private Process search;
    /** Counts the searches, so a search that starts after it was stopped is stopped at once. */
    private int searchNumber;
    private boolean searching;
    private String searchProblem;
    /** True while showing the connection rather than the list of monitors. */
    private boolean showingConnection;
    private JLabel connectionText;
    private JLabel readingText;
    private boolean closed;

    /**
     * @param owner the window to show it in
     */
    public ErgConnectView(JFrame owner) {
        this.owner = owner;
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Theme.BACKGROUND);
        body.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(24, 28, 24, 28)));
        body.setPreferredSize(new Dimension(560, 520));
        // Clicks on the body stay in it, and do not reach the dimmed screen.
        body.addMouseListener(new MouseAdapter() { });

        overlay = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(new Color(0, 0, 0, 120));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        overlay.setOpaque(false);
        overlay.add(body);
        // The screen behind cannot be clicked while the window is open.
        overlay.addMouseListener(new MouseAdapter() { });
        overlay.addMouseMotionListener(new MouseAdapter() { });
        overlay.registerKeyboardAction(e -> close(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        resize = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fitOverlay();
            }
        };
    }

    /** Shows the window over the game; returns at once. */
    public void show() {
        JRootPane root = owner.getRootPane();
        root.getLayeredPane().add(overlay, JLayeredPane.MODAL_LAYER);
        root.addComponentListener(resize);
        fitOverlay();
        bluetooth.addListener(listener);
        showingConnection = bluetooth.state() != ErgBluetooth.State.DISCONNECTED;
        if (showingConnection) {
            showConnection();
        } else {
            checkSupport();
        }
        overlay.requestFocusInWindow();
    }

    private void fitOverlay() {
        JLayeredPane layers = owner.getRootPane().getLayeredPane();
        overlay.setBounds(0, 0, layers.getWidth(), layers.getHeight());
        overlay.revalidate();
        overlay.repaint();
    }

    /** Closes the window; the game can be used again. */
    private void close() {
        if (closed) {
            return;
        }
        closed = true;
        bluetooth.removeListener(listener);
        stopSearch();
        JRootPane root = owner.getRootPane();
        root.removeComponentListener(resize);
        JLayeredPane layers = root.getLayeredPane();
        layers.remove(overlay);
        layers.repaint();
        owner.getContentPane().requestFocusInWindow();
    }

    // ---------------------------------------------------------------- support

    private void checkSupport() {
        page("Anslut SkiErg", "Kontrollerar Bluetooth-stödet …");
        body.add(progress(true));
        finish(List.of(closeButton("Avbryt")));
        background(() -> {
            boolean python = bluetooth.hasPython();
            boolean support = python && bluetooth.hasSupport();
            SwingUtilities.invokeLater(() -> {
                if (closed) {
                    return;
                }
                if (support) {
                    startSearch();
                } else if (!python) {
                    page("Python behövs", "Spelet använder Python 3 för att prata Bluetooth med SkiErgen, och det "
                            + "hittades inte på datorn. Installera Python 3 från python.org och starta om spelet.");
                    finish(List.of(closeButton("Stäng")));
                } else {
                    offerInstall(null);
                }
            });
        });
    }

    private void offerInstall(String problem) {
        page("Installera Bluetooth-stöd", "Första gången behöver spelet installera Bluetooth-stödet (Python-"
                + "biblioteket bleak). Det tar ungefär en minut och behöver internet.");
        if (problem != null) {
            body.add(Box.createVerticalStrut(10));
            body.add(text(problem, BAD, Font.PLAIN));
        }
        JButton install = OptionButton.action("Installera", true);
        install.addActionListener(e -> install());
        finish(List.of(closeButton("Avbryt"), install));
    }

    private void install() {
        page("Installerar Bluetooth-stöd …", "Det tar ungefär en minut.");
        JLabel line = text(" ", Theme.MUTED, Font.PLAIN);
        body.add(Box.createVerticalStrut(10));
        body.add(progress(true));
        body.add(Box.createVerticalStrut(8));
        body.add(line);
        finish(List.of());
        background(() -> {
            Optional<String> problem = bluetooth.installSupport(text -> SwingUtilities.invokeLater(
                    () -> line.setText(shorten(text))));
            SwingUtilities.invokeLater(() -> {
                if (closed) {
                    return;
                }
                if (problem.isEmpty()) {
                    startSearch();
                } else {
                    offerInstall(problem.get());
                }
            });
        });
    }

    // ---------------------------------------------------------------- searching

    private void startSearch() {
        stopSearch();
        showingConnection = false;
        found.clear();
        searching = true;
        searchProblem = null;
        showSearch();
        ErgBluetooth.ScanListener scanListener = new ErgBluetooth.ScanListener() {
            @Override
            public void found(ErgBluetooth.Device device) {
                SwingUtilities.invokeLater(() -> {
                    if (closed) {
                        return;
                    }
                    found.add(device);
                    found.sort((a, b) -> Integer.compare(b.signal(), a.signal()));
                    showSearch();
                });
            }

            @Override
            public void done(String problem) {
                SwingUtilities.invokeLater(() -> {
                    searching = false;
                    searchProblem = problem;
                    if (closed) {
                        return;
                    }
                    if (ErgBluetooth.NEEDS_SUPPORT.equals(problem)) {
                        offerInstall(null);
                    } else if (!showingConnection) {
                        showSearch();
                    }
                });
            }
        };
        int number = ++searchNumber;
        // Starting Python can take a moment: not on the event dispatch thread.
        background(() -> {
            Process started = bluetooth.scan(scanListener).orElse(null);
            SwingUtilities.invokeLater(() -> {
                if (started == null) {
                    return;
                }
                if (closed || number != searchNumber || showingConnection) {
                    started.destroy();
                } else {
                    search = started;
                }
            });
        });
    }

    private void stopSearch() {
        searchNumber++;
        if (search != null) {
            Process stopping = search;
            search = null;
            stopping.destroy();
        }
    }

    private void showSearch() {
        if (showingConnection) {
            return;
        }
        page("Anslut SkiErg", "Slå på SkiErgens mätare (PM5): tryck på en knapp på den så att skärmen tänds. "
                + "Mätaren får inte vara ansluten till en annan app samtidigt, till exempel ErgData.");
        body.add(Box.createVerticalStrut(14));
        if (searching) {
            body.add(text("Söker efter mätare i närheten …", Theme.TITLE, Font.BOLD));
            body.add(Box.createVerticalStrut(6));
            body.add(progress(true));
        } else if (searchProblem != null) {
            body.add(text(searchProblem, BAD, Font.PLAIN));
        } else if (found.isEmpty()) {
            body.add(text("Hittade ingen SkiErg. Kontrollera att mätaren är på och att Bluetooth är på i datorn, "
                    + "och sök igen.", BAD, Font.PLAIN));
        } else {
            body.add(text("Välj din SkiErg:", Theme.TITLE, Font.BOLD));
        }
        Optional<ErgBluetooth.Device> last = bluetooth.remembered();
        for (ErgBluetooth.Device device : found) {
            boolean known = last.isPresent() && last.get().id().equals(device.id());
            String label = "<html><b>" + device.name() + "</b><br><span style='font-size:90%'>"
                    + signalText(device.signal()) + (known ? " · ansluten förra gången" : "") + "</span></html>";
            JButton button = OptionButton.action(label, known);
            button.setHorizontalAlignment(JButton.LEFT);
            button.setPreferredSize(new Dimension(0, 58));
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            button.addActionListener(e -> {
                stopSearch();
                showingConnection = true;
                bluetooth.connectLater(device);
                showConnection();
            });
            body.add(Box.createVerticalStrut(8));
            body.add(button);
        }
        JButton again = OptionButton.action("Sök igen", false);
        again.setEnabled(!searching);
        again.addActionListener(e -> startSearch());
        finish(List.of(closeButton("Avbryt"), again));
    }

    private static String signalText(int dBm) {
        if (dBm == 0) {
            return "Signal okänd";
        }
        String strength = dBm >= -60 ? "stark" : dBm >= -75 ? "bra" : "svag";
        return "Signal " + strength;
    }

    // ---------------------------------------------------------------- connection

    private void showConnection() {
        String name = bluetooth.device().map(ErgBluetooth.Device::name).orElse("SkiErg");
        page(name, "Dra i SkiErgen för att se att farten kommer fram.");
        body.add(Box.createVerticalStrut(18));
        connectionText = text(" ", Theme.TITLE, Font.BOLD);
        connectionText.setFont(Theme.font(Font.BOLD, 20));
        readingText = text(" ", Theme.MUTED, Font.PLAIN);
        readingText.setFont(Theme.font(Font.PLAIN, 18));
        body.add(connectionText);
        body.add(Box.createVerticalStrut(8));
        body.add(readingText);
        JButton other = OptionButton.action("Välj en annan", false);
        other.addActionListener(e -> {
            bluetooth.disconnectLater();
            startSearch();
        });
        JButton done = OptionButton.action("Klar", true);
        done.addActionListener(e -> close());
        finish(List.of(other, done));
        refreshConnection();
    }

    private void refreshConnection() {
        if (!showingConnection || connectionText == null) {
            return;
        }
        ErgReading reading = bluetooth.reading();
        Optional<String> problem = bluetooth.problem();
        switch (bluetooth.state()) {
            case CONNECTED -> {
                connectionText.setText("● Ansluten");
                connectionText.setForeground(GOOD);
                readingText.setText(reading.metersPerSecond() > 0
                        ? String.format(Locale.ROOT, "%s /500 m · %.0f drag/min", reading.paceText(),
                        reading.strokesPerMinute())
                        : "Ingen fart än – dra i SkiErgen");
            }
            case CONNECTING -> {
                connectionText.setText("Ansluter …");
                connectionText.setForeground(Theme.TITLE);
                readingText.setText(problem.orElse("Det kan ta några sekunder."));
            }
            case NOT_FOUND -> {
                connectionText.setText("Hittar inte mätaren – försöker igen …");
                connectionText.setForeground(BAD);
                readingText.setText("Tryck på en knapp på mätaren så att den vaknar.");
            }
            case DISCONNECTED -> {
                connectionText.setText("Inte ansluten");
                connectionText.setForeground(BAD);
                readingText.setText(problem.orElse(" "));
            }
            default -> throw new IllegalStateException("Unknown state: " + bluetooth.state());
        }
        readingText.setForeground(problem.isPresent() && bluetooth.state() != ErgBluetooth.State.CONNECTED
                ? BAD : Theme.MUTED);
        // A long problem text wraps: let the window fit it.
        body.revalidate();
    }

    // ---------------------------------------------------------------- layout

    private void page(String title, String explanation) {
        body.removeAll();
        JLabel heading = new JLabel(title);
        heading.setFont(Theme.font(Font.BOLD, 24));
        heading.setForeground(Theme.TITLE);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(heading);
        body.add(Box.createVerticalStrut(8));
        body.add(text(explanation, Theme.MUTED, Font.PLAIN));
    }

    /** Puts the buttons at the bottom and shows the page. */
    private void finish(List<JButton> buttons) {
        body.add(Box.createVerticalGlue());
        if (!buttons.isEmpty()) {
            JPanel row = new JPanel(new GridLayout(1, buttons.size(), 10, 0));
            row.setOpaque(false);
            buttons.forEach(row::add);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
            row.setPreferredSize(new Dimension(0, 46));
            body.add(Box.createVerticalStrut(16));
            body.add(row);
        }
        body.revalidate();
        body.repaint();
    }

    private JButton closeButton(String text) {
        JButton close = OptionButton.action(text, false);
        close.addActionListener(e -> close());
        return close;
    }

    /** A label whose text wraps to the width of the window. */
    private static JLabel text(String text, Color color, int style) {
        JLabel label = new WrappingLabel();
        label.setText(text);
        label.setFont(Theme.font(style, 15));
        label.setForeground(color);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JComponent progress(boolean indeterminate) {
        // Always running: how long the work takes is not known.
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(indeterminate);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10));
        return bar;
    }

    private static String shorten(String line) {
        return line.length() > 70 ? line.substring(0, 67) + "…" : line;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static void background(Runnable task) {
        Thread thread = new Thread(task, "SkiErg-fönster");
        thread.setDaemon(true);
        thread.start();
    }

    /** A label that keeps its text wrapped when the text is changed later. */
    private static final class WrappingLabel extends JLabel {
        @Override
        public void setText(String text) {
            super.setText(text == null || text.startsWith("<html>") ? text
                    : "<html><div style='width:380px'>" + escape(text) + "</div></html>");
        }
    }
}
