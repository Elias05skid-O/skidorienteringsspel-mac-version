package com.skidorientering.views;

import com.skidorientering.models.gamepad.Gamepads;
import com.skidorientering.models.gamepad.Gamepads.Button;
import com.skidorientering.models.gamepad.Gamepads.Pad;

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
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.desktop.AppForegroundEvent;
import java.awt.desktop.AppForegroundListener;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The screen before a race with several players: the players connect their game controllers (Xbox
 * controllers) and join by pressing A. The screen is then split into one part per player.
 */
public final class ControllerLobbyView {
    /** The players' colours, in order: blue, red, green, orange. */
    public static final List<Color> PLAYER_COLORS = List.of(new Color(30, 110, 200), new Color(215, 45, 55),
            new Color(25, 150, 75), new Color(230, 135, 20), new Color(130, 60, 200), new Color(0, 150, 160),
            new Color(220, 70, 160), new Color(140, 90, 40));
    private static final int POLL_MILLIS = 30;
    /** Opens the Bluetooth part of System Settings on macOS. */
    private static final String BLUETOOTH_SETTINGS = "x-apple.systempreferences:com.apple.BluetoothSettings";
    /** What the controller does in the race, as short lines. */
    public static final List<String> CONTROLLER_HELP = List.of("Vänster spak: åkriktning",
            "Höger spak: vrid kartan", "RT: gas  ·  LT: broms", "A: boost (laddas upp)", "☰: meny");

    /**
     * A player who has joined.
     * @param number the player's number, from 1
     * @param padId the controller's id, see {@link Pad#id()}
     * @param padName the controller's name
     * @param color the player's colour
     */
    public record Player(int number, int padId, String padName, Color color) {
        /**
         * @return the name shown to the players, such as "Spelare 1"
         */
        public String name() {
            return "Spelare " + number;
        }
    }

    private final JFrame frame;
    private final Consumer<List<Player>> onStart;
    private final Runnable onBack;
    private final Timer timer;
    /** The joined controllers' ids, in the order they joined. */
    private final List<Integer> joined = new ArrayList<>();
    private final Map<Integer, String> names = new HashMap<>();
    /** The buttons held at the last reading, per controller, so a press is only counted once. */
    private final Map<Integer, Set<Button>> held = new HashMap<>();
    private final List<SlotPanel> slots = new ArrayList<>();
    private final JLabel connectedText = new JLabel();
    private final JButton start = OptionButton.action("Starta", true);
    private boolean closed;
    /** True after the Bluetooth settings were opened, until the game is in full screen again. */
    private boolean leftForBluetooth;
    /** True once the game has been in the background since the Bluetooth settings were opened. */
    private boolean wasAway;
    private AppForegroundListener returnListener;

    /**
     * Creates the screen.
     * @param courseName the course that will be skied, shown at the top
     * @param earlier the controllers that joined last time, by id: they are joined again if still connected
     * @param onStart called with the players when the race starts
     * @param onBack called when the players go back to the course list
     */
    public ControllerLobbyView(String courseName, List<Integer> earlier, Consumer<List<Player>> onStart,
                               Runnable onBack) {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("ControllerLobbyView must be created on the event dispatch thread");
        }
        this.onStart = onStart;
        this.onBack = onBack;
        Gamepads pads = Gamepads.get();
        for (Pad pad : pads.pads()) {
            if (earlier.contains(pad.id()) && joined.size() < Gamepads.MAX_PADS) {
                joined.add(pad.id());
                names.put(pad.id(), pad.name());
            }
        }
        frame = new JFrame("Elias skidorienteringsspel – flera spelare");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setContentPane(createContent(courseName));
        frame.setSize(1100, 760);
        Theme.fillScreen(frame);
        timer = new Timer(POLL_MILLIS, e -> poll());
        refresh(pads.pads());
    }

    /**
     * Shows the screen and starts listening to the controllers.
     */
    public void show() {
        Theme.showFullScreen(frame);
        timer.start();
    }

    private JPanel createContent(String courseName) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(Theme.BACKGROUND);
        panel.setBorder(BorderFactory.createEmptyBorder(36, 60, 36, 60));

        JLabel title = new JLabel("Flera spelare");
        title.setFont(Theme.font(Font.BOLD, 44));
        title.setForeground(Theme.TITLE);
        JLabel course = new JLabel(courseName);
        course.setFont(Theme.font(Font.PLAIN, 20));
        course.setForeground(Theme.MUTED);
        JLabel how = new JLabel("Anslut 1–" + Gamepads.MAX_PADS + " Xbox-kontroller och tryck A på kontrollen för att gå med. "
                + "Starta här eller med menyknappen på en kontroll.");
        how.setFont(Theme.font(Font.PLAIN, 17));
        how.setForeground(Theme.TITLE);

        // The players' places, four in a row.
        int slotRows = (Gamepads.MAX_PADS + 3) / 4;
        JPanel grid = new JPanel(new GridLayout(slotRows, 4, 16, 16));
        grid.setOpaque(false);
        for (int i = 0; i < Gamepads.MAX_PADS; i++) {
            SlotPanel slot = new SlotPanel(i);
            slots.add(slot);
            grid.add(slot);
        }
        grid.setPreferredSize(new Dimension(1000, 150 * slotRows));
        grid.setMaximumSize(new Dimension(1400, 150 * slotRows));

        connectedText.setFont(Theme.font(Font.PLAIN, 15));
        connectedText.setForeground(Theme.MUTED);
        JLabel pairing = new JLabel("<html><div style='width:760px;text-align:center'>Ny kontroll: tryck på "
                + "knappen nedan, håll in den lilla parkopplingsknappen ovanpå kontrollen tills Xbox-knappen blinkar "
                + "snabbt och välj kontrollen i listan. Klicka sedan på spelet igen (eller ⌘-Tab), så kommer du "
                + "tillbaka hit. Nästa gång räcker det att trycka på Xbox-knappen.</div></html>");
        pairing.setFont(Theme.font(Font.PLAIN, 14));
        pairing.setForeground(Theme.MUTED);
        pairing.setHorizontalAlignment(JLabel.CENTER);

        JButton bluetooth = OptionButton.action("Öppna Bluetooth-inställningar", false);
        bluetooth.setFocusable(false);
        bluetooth.addActionListener(e -> openBluetooth());
        bluetooth.setPreferredSize(new Dimension(360, 44));
        bluetooth.setMaximumSize(new Dimension(360, 44));

        JLabel controls = new JLabel("<html><div style='width:900px;text-align:center'><b>Fri åkning, alla med samma fart."
                + "</b> Alla startar samtidigt.<br>" + String.join("  ·  ", CONTROLLER_HELP) + "</div></html>");
        controls.setFont(Theme.font(Font.PLAIN, 17));
        controls.setForeground(Theme.TITLE);
        controls.setHorizontalAlignment(JLabel.CENTER);

        JPanel buttons = new JPanel(new GridLayout(1, 2, 16, 0));
        buttons.setOpaque(false);
        JButton back = OptionButton.action("← Tillbaka", false);
        back.addActionListener(e -> goBack());
        start.addActionListener(e -> startRace());
        buttons.add(back);
        buttons.add(start);
        buttons.setPreferredSize(new Dimension(560, 56));
        buttons.setMaximumSize(new Dimension(560, 56));
        panel.registerKeyboardAction(e -> goBack(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        for (JComponent c : new JComponent[] {title, course, how, grid, connectedText, pairing, bluetooth, controls,
            buttons}) {
            c.setAlignmentX(Component.CENTER_ALIGNMENT);
        }
        panel.add(Box.createVerticalGlue());
        panel.add(title);
        panel.add(Box.createVerticalStrut(4));
        panel.add(course);
        panel.add(Box.createVerticalStrut(28));
        panel.add(how);
        panel.add(Box.createVerticalStrut(20));
        panel.add(grid);
        panel.add(Box.createVerticalStrut(14));
        panel.add(connectedText);
        panel.add(Box.createVerticalStrut(6));
        panel.add(pairing);
        panel.add(Box.createVerticalStrut(10));
        panel.add(bluetooth);
        panel.add(Box.createVerticalStrut(24));
        panel.add(controls);
        panel.add(Box.createVerticalStrut(24));
        panel.add(buttons);
        panel.add(Box.createVerticalGlue());
        return panel;
    }

    /** Reads the controllers: A joins, B leaves, the menu button starts. */
    private void poll() {
        if (closed) {
            return;
        }
        List<Pad> pads = Gamepads.get().pads();
        boolean startPressed = false;
        for (Pad pad : pads) {
            Set<Button> before = held.getOrDefault(pad.id(), Set.of());
            boolean a = pad.isPressed(Button.A) && !before.contains(Button.A);
            boolean b = pad.isPressed(Button.B) && !before.contains(Button.B);
            boolean menu = pad.isPressed(Button.MENU) && !before.contains(Button.MENU);
            if (a && !joined.contains(pad.id()) && joined.size() < Gamepads.MAX_PADS) {
                joined.add(pad.id());
            } else if (b && joined.contains(pad.id())) {
                joined.remove(Integer.valueOf(pad.id()));
            } else if (menu && joined.contains(pad.id())) {
                startPressed = true;
            }
            names.put(pad.id(), pad.name());
            held.put(pad.id(), pad.pressed());
        }
        refresh(pads);
        if (startPressed) {
            startRace();
        }
    }

    /** Shows who has joined, and drops controllers that are no longer connected. */
    private void refresh(List<Pad> pads) {
        joined.removeIf(id -> pads.stream().noneMatch(p -> p.id() == id));
        for (int i = 0; i < slots.size(); i++) {
            Integer id = i < joined.size() ? joined.get(i) : null;
            slots.get(i).show(id == null ? null : names.get(id));
        }
        String problem = Gamepads.get().problem();
        if (problem != null) {
            connectedText.setForeground(new Color(190, 40, 40));
            connectedText.setText(problem);
        } else {
            int free = pads.size() - joined.size();
            connectedText.setText(pads.isEmpty() ? "Ingen kontroll ansluten ännu"
                    : pads.size() + (pads.size() == 1 ? " kontroll ansluten" : " kontroller anslutna")
                    + (free > 0 ? " – " + free + " har inte tryckt A ännu" : ""));
        }
        start.setEnabled(!joined.isEmpty());
        start.setText(joined.isEmpty() ? "Starta" : "Starta med " + joined.size() + " spelare");
    }

    private void startRace() {
        if (closed || joined.isEmpty()) {
            return;
        }
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < joined.size(); i++) {
            int id = joined.get(i);
            players.add(new Player(i + 1, id, names.getOrDefault(id, "Kontroll"), PLAYER_COLORS.get(i)));
        }
        close();
        onStart.accept(players);
        frame.dispose();
    }

    private void goBack() {
        if (closed) {
            return;
        }
        close();
        onBack.run();
        frame.dispose();
    }

    /**
     * Opens the Bluetooth settings over the game, to connect a controller. The game leaves full screen, and
     * goes back to it when the player comes back to the game.
     */
    private void openBluetooth() {
        listenForReturn();
        leftForBluetooth = true;
        Theme.leaveFullScreen(frame);
        try {
            new ProcessBuilder("open", BLUETOOTH_SETTINGS).start();
        } catch (IOException e) {
            leftForBluetooth = false;
            Theme.showFullScreen(frame);
            connectedText.setText("Kunde inte öppna Bluetooth-inställningarna: " + e.getMessage());
        }
    }

    /** Back in full screen once the player has been in another app and comes back to the game. */
    private void listenForReturn() {
        if (returnListener != null || !Desktop.isDesktopSupported()
                || !Desktop.getDesktop().isSupported(Desktop.Action.APP_EVENT_FOREGROUND)) {
            return;
        }
        returnListener = new AppForegroundListener() {
            @Override
            public void appRaisedToForeground(AppForegroundEvent e) {
                SwingUtilities.invokeLater(() -> {
                    if (leftForBluetooth && wasAway && !closed) {
                        leftForBluetooth = false;
                        wasAway = false;
                        Theme.showFullScreen(frame);
                    }
                });
            }

            @Override
            public void appMovedToBackground(AppForegroundEvent e) {
                SwingUtilities.invokeLater(() -> wasAway = leftForBluetooth);
            }
        };
        Desktop.getDesktop().addAppEventListener(returnListener);
    }

    private void close() {
        closed = true;
        timer.stop();
        if (returnListener != null) {
            Desktop.getDesktop().removeAppEventListener(returnListener);
            returnListener = null;
        }
    }

    /** One player's place: grey until a controller joins, then in the player's colour. */
    private static final class SlotPanel extends JPanel {
        private final int index;
        private final JLabel name = new JLabel();
        private final JLabel detail = new JLabel();
        private boolean taken;

        SlotPanel(int index) {
            super(new BorderLayout());
            this.index = index;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
            name.setFont(Theme.font(Font.BOLD, 24));
            detail.setFont(Theme.font(Font.PLAIN, 14));
            name.setText("Spelare " + (index + 1));
            add(name, BorderLayout.NORTH);
            add(detail, BorderLayout.CENTER);
        }

        void show(String padName) {
            taken = padName != null;
            name.setForeground(taken ? Color.WHITE : Theme.MUTED);
            detail.setForeground(taken ? Color.WHITE : Theme.MUTED);
            detail.setText(taken ? "<html>✓ Med<br><span style='font-size:90%'>" + escape(padName)
                    + "</span><br><br>B = lämna</html>" : "<html>Tryck A på en<br>kontroll för att gå med</html>");
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.paintRounded(g, this, taken ? PLAYER_COLORS.get(index) : Theme.CARD,
                    taken ? PLAYER_COLORS.get(index).darker() : Theme.BORDER);
            super.paintComponent(g);
        }

        private static String escape(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }
}
