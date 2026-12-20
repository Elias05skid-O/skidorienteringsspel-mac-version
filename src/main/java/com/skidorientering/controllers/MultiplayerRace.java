package com.skidorientering.controllers;

import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.SkiingMode;
import com.skidorientering.views.ControllerLobbyView.Player;
import com.skidorientering.views.MultiplayerView;
import com.skidorientering.views.RaceStatus;
import com.skidorientering.views.RaceView;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A race with several players on the same course, each steered with a game controller and shown in a part of
 * a split screen. Each player has a race of their own ({@link RaceController}); this class reads the
 * controllers, shows the others as dots on each map and keeps the standings at the top up to date.
 */
public final class MultiplayerRace {
    /** How often the controllers are read and the standings updated, in milliseconds. */
    private static final int FRAME_MILLIS = 16;

    private final List<Player> players;
    private final List<RaceView> views;
    private final List<GamepadPlayer> pads = new ArrayList<>();
    private final List<RaceController> races = new ArrayList<>();
    private final MultiplayerView window;
    private final Timer timer;
    private final int controlCount;
    private final Runnable onEnd;
    private final List<Boolean> shownConnected = new ArrayList<>();
    private String shownStandings = "";
    private boolean ended;

    /**
     * Starts the race: one {@link RaceController} per player.
     * @param title the course name
     * @param subtitle the date and other details
     * @param setup the course, map and speeds
     * @param mode how all players steer
     * @param players the players, in order
     * @param views one view per player, made with {@link RaceView#forPlayer}, in the same order
     * @param onEnd called when the players stop the race
     */
    public MultiplayerRace(String title, String subtitle, RaceSetup setup, SkiingMode mode, List<Player> players,
                           List<RaceView> views, Runnable onEnd) {
        if (players.size() != views.size() || players.isEmpty()) {
            throw new IllegalArgumentException("One view per player is needed");
        }
        this.players = List.copyOf(players);
        this.views = List.copyOf(views);
        this.onEnd = onEnd;
        controlCount = setup.layout() == null ? 0 : setup.layout().controls().size();
        String[] help = GamepadPlayer.help(mode);
        List<JComponent> parts = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            Player player = players.get(i);
            RaceView view = views.get(i);
            GamepadPlayer pad = new GamepadPlayer(player.padId());
            RaceController race = new RaceController(setup, mode, view, pad);
            pad.setListener(race);
            view.setHelp(help[0], help[1]);
            view.setResultHint("Y = åk igen");
            view.setPlayerDetail(player.padName());
            pads.add(pad);
            races.add(race);
            shownConnected.add(true);
            parts.add(view.getComponent());
        }
        window = new MultiplayerView(title, subtitle, parts, help[1].replace("  ·  ", "<br>"), this::end);
        timer = new Timer(FRAME_MILLIS, e -> frame());
        updateStandings();
    }

    /**
     * Shows the window and starts reading the controllers.
     */
    public void show() {
        window.show();
        timer.start();
    }

    private void frame() {
        if (ended) {
            return;
        }
        for (int i = 0; i < pads.size(); i++) {
            GamepadPlayer pad = pads.get(i);
            pad.poll();
            if (pad.isConnected() != shownConnected.get(i)) {
                shownConnected.set(i, pad.isConnected());
                views.get(i).setPlayerDetail(pad.isConnected() ? players.get(i).padName()
                        : "KONTROLLEN ÄR INTE ANSLUTEN – slå på den igen");
            }
        }
        showOthers();
        updateStandings();
    }

    /** Each map shows where the other players are. */
    private void showOthers() {
        for (int i = 0; i < views.size(); i++) {
            List<Point2D> positions = new ArrayList<>();
            List<Color> colors = new ArrayList<>();
            for (int j = 0; j < races.size(); j++) {
                RaceStatus status = races.get(j).status();
                if (j != i && status != null) {
                    positions.add(status.position());
                    colors.add(players.get(j).color());
                }
            }
            views.get(i).showOthers(positions, colors);
        }
    }

    /** The players in order: the finished by time, then by how many controls they have taken. */
    private void updateStandings() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparing((Integer i) -> !finished(i))
                .thenComparing(i -> finished(i) ? seconds(i) : -taken(i))
                .thenComparing(i -> finished(i) ? 0 : seconds(i)));
        StringBuilder html = new StringBuilder();
        for (int place = 0; place < order.size(); place++) {
            int i = order.get(place);
            Player player = players.get(i);
            if (place > 0) {
                html.append("&nbsp;&nbsp;&nbsp;&nbsp;");
            }
            html.append("<b style='color:").append(MultiplayerView.html(player.color())).append("'>")
                    .append(place + 1).append(". ").append(player.name()).append("</b> ");
            if (finished(i)) {
                html.append("i mål ").append(time(seconds(i)));
            } else if (controlCount > 0) {
                html.append(Math.min(taken(i), controlCount)).append("/").append(controlCount).append(" kontroller");
            }
        }
        String text = html.toString();
        if (!text.equals(shownStandings)) {
            shownStandings = text;
            window.setStandings(text);
        }
    }

    private boolean finished(int i) {
        RaceStatus status = races.get(i).status();
        return status != null && status.finished();
    }

    private double seconds(int i) {
        RaceStatus status = races.get(i).status();
        return status == null ? 0 : status.raceSeconds();
    }

    private int taken(int i) {
        RaceStatus status = races.get(i).status();
        return status == null ? 0 : status.punchTimes().size();
    }

    private static String time(double seconds) {
        long whole = Math.round(Math.floor(seconds));
        return whole >= 3600 ? String.format("%d:%02d:%02d", whole / 3600, whole / 60 % 60, whole % 60)
                : String.format("%d:%02d", whole / 60, whole % 60);
    }

    /** Stops every player's race, closes the window and goes back. */
    private void end() {
        if (ended) {
            return;
        }
        ended = true;
        timer.stop();
        races.forEach(RaceController::stop);
        onEnd.run();
        window.close();
    }
}
