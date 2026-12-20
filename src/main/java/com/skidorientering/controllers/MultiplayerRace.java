package com.skidorientering.controllers;

import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.SkiingMode;
import com.skidorientering.views.ControllerLobbyView;
import com.skidorientering.views.ControllerLobbyView.Player;
import com.skidorientering.views.MultiplayerView;
import com.skidorientering.views.RaceStatus;
import com.skidorientering.views.RaceView;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A race with several players on the same course in the free mode, each steered with a game controller and
 * shown in a part of a split screen. Everyone has the same speed and starts at the same time after a
 * countdown, so the race clocks can be compared.
 *
 * <p>Each player has a race of their own ({@link RaceController}); this class reads the controllers, runs the
 * countdown, shows the others as dots on each map and keeps the leaderboard at the top up to date: who was
 * first to the latest control reached by anyone, and how far behind the others are.</p>
 */
public final class MultiplayerRace {
    /** How often the controllers are read and the leaderboard updated, in milliseconds. */
    private static final int FRAME_MILLIS = 16;
    /** The countdown before the start, in seconds. */
    private static final int COUNTDOWN_SECONDS = 3;
    /** How long "Kör!" is shown after the start, in seconds. */
    private static final double GO_SHOWN_SECONDS = 1.2;

    private final List<Player> players;
    private final List<RaceView> views;
    private final List<GamepadPlayer> pads = new ArrayList<>();
    private final List<RaceController> races = new ArrayList<>();
    private final MultiplayerView window;
    private final Timer timer;
    private final int controlCount;
    private final Runnable onEnd;
    private final List<Boolean> shownConnected = new ArrayList<>();
    private final String skiingHelp = String.join("  ·  ", ControllerLobbyView.CONTROLLER_HELP);
    private String shownBoard = "";
    /** When the start goes, in {@link System#nanoTime()}. */
    private long startNanos;
    private boolean racing;
    private int shownCountdown = -1;
    private boolean ended;

    /**
     * Gets the race ready: one {@link RaceController} per player, waiting for the start.
     * @param title the course name
     * @param subtitle the date and other details
     * @param setup the course, map and speeds
     * @param players the players, in order
     * @param views one view per player, made with {@link RaceView#forPlayer}, in the same order
     * @param onEnd called when the players stop the race
     */
    public MultiplayerRace(String title, String subtitle, RaceSetup setup, List<Player> players,
                           List<RaceView> views, Runnable onEnd) {
        if (players.size() != views.size() || players.isEmpty()) {
            throw new IllegalArgumentException("One view per player is needed");
        }
        this.players = List.copyOf(players);
        this.views = List.copyOf(views);
        this.onEnd = onEnd;
        controlCount = setup.layout() == null ? 0 : setup.layout().controls().size();
        List<JComponent> parts = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            Player player = players.get(i);
            RaceView view = views.get(i);
            GamepadPlayer pad = new GamepadPlayer(player.padId());
            RaceController race = new RaceController(setup, SkiingMode.FREE, view, pad);
            view.setResultHint("Vänta på de andra  ·  ☰ = ny start för alla");
            view.setPlayerDetail(player.padName());
            pads.add(pad);
            races.add(race);
            shownConnected.add(true);
            parts.add(view.getComponent());
        }
        window = new MultiplayerView(title, subtitle, parts,
                String.join("<br>", ControllerLobbyView.CONTROLLER_HELP), this::end);
        timer = new Timer(FRAME_MILLIS, e -> frame());
        newStart();
    }

    /**
     * Shows the window and starts the countdown.
     */
    public void show() {
        window.show();
        newStart();
        timer.start();
    }

    /** Everyone back to the start, and a new countdown. */
    private void newStart() {
        races.forEach(RaceController::waitAtStart);
        pads.forEach(p -> p.setGated(true));
        startNanos = System.nanoTime() + COUNTDOWN_SECONDS * 1_000_000_000L;
        racing = false;
        shownCountdown = -1;
        shownBoard = "";
        countdown();
    }

    private void frame() {
        if (ended) {
            return;
        }
        boolean restart = false;
        for (int i = 0; i < pads.size(); i++) {
            GamepadPlayer pad = pads.get(i);
            pad.poll();
            restart |= pad.menuPressed();
            if (pad.isConnected() != shownConnected.get(i)) {
                shownConnected.set(i, pad.isConnected());
                views.get(i).setPlayerDetail(pad.isConnected() ? players.get(i).padName()
                        : "KONTROLLEN ÄR INTE ANSLUTEN – slå på den igen");
            }
        }
        if (restart) {
            newStart();
            return;
        }
        if (!racing) {
            countdown();
        }
        showOthers();
        if (racing && System.nanoTime() - startNanos > GO_SHOWN_SECONDS * 1e9) {
            updateLeaderboard();
        }
    }

    /** Counts down to the start, and starts everyone at the same moment. */
    private void countdown() {
        long left = startNanos - System.nanoTime();
        if (left <= 0) {
            racing = true;
            races.forEach(RaceController::go);
            pads.forEach(p -> p.setGated(false));
            window.setStandings("<span style='font-size:150%'><b>KÖR!</b></span>");
            return;
        }
        int seconds = (int) Math.ceil(left / 1e9);
        if (seconds != shownCountdown) {
            shownCountdown = seconds;
            window.setStandings("<span style='font-size:150%'>Starten går om <b>" + seconds + "</b></span>");
            views.forEach(v -> v.setHelp("Starten går om " + seconds + " …  ·  håll RT för gas", skiingHelp));
        }
    }

    /** Each map shows where the other players are, see-through so the player's own arrow stands out. */
    private void showOthers() {
        for (int i = 0; i < views.size(); i++) {
            List<RaceView.OtherSkier> others = new ArrayList<>();
            for (int j = 0; j < races.size(); j++) {
                RaceStatus status = races.get(j).status();
                if (j != i && status != null) {
                    others.add(new RaceView.OtherSkier(status.position(), status.heading(), players.get(j).color(),
                            String.valueOf(players.get(j).number())));
                }
            }
            views.get(i).showOthers(others);
        }
    }

    /**
     * The leaderboard: the latest control anyone has reached, who was there first with their time, and how
     * far behind the others were there. Those not there yet are behind by at least the time since the first
     * one was there, shown with "…".
     */
    private void updateLeaderboard() {
        List<List<Double>> punches = new ArrayList<>();
        List<Double> clocks = new ArrayList<>();
        for (RaceController race : races) {
            RaceStatus status = race.status();
            punches.add(status == null ? List.of() : status.punchTimes());
            clocks.add(status == null ? 0 : status.raceSeconds());
        }
        String board = leaderboard(players, punches, clocks, controlCount);
        if (!board.equals(shownBoard)) {
            shownBoard = board;
            window.setStandings(board);
        }
    }

    /**
     * Makes the leaderboard text.
     * @param players the players
     * @param punches each player's race time at each control reached, and at the finish last
     * @param clocks each player's race clock now
     * @param controlCount how many controls the course has, not counting the finish
     * @return the leaderboard as HTML
     */
    static String leaderboard(List<Player> players, List<List<Double>> punches, List<Double> clocks,
                              int controlCount) {
        int latest = punches.stream().mapToInt(List::size).max().orElse(0);
        if (latest == 0) {
            return "<b>Mot kontroll 1</b> – ingen är framme än";
        }
        int index = latest - 1;
        List<Integer> there = new ArrayList<>();
        List<Integer> notThere = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            (punches.get(i).size() >= latest ? there : notThere).add(i);
        }
        there.sort(Comparator.comparingDouble(i -> punches.get(i).get(index)));
        // The ones not there yet: the closest (most controls taken) first.
        notThere.sort(Comparator.comparingInt((Integer i) -> -punches.get(i).size()));
        double first = punches.get(there.getFirst()).get(index);

        StringBuilder html = new StringBuilder("<b>").append(latest > controlCount ? "Mål" : "Kontroll " + latest)
                .append("</b>");
        int place = 1;
        for (int i : there) {
            double time = punches.get(i).get(index);
            boolean leader = place == 1;
            html.append("&nbsp;&nbsp;&nbsp;&nbsp;").append(name(players.get(i), place++)).append(' ')
                    .append(leader ? time(time) : "+" + time(time - first));
        }
        for (int i : notThere) {
            double behind = Math.max(0, clocks.get(i) - first);
            html.append("&nbsp;&nbsp;&nbsp;&nbsp;").append(name(players.get(i), place++))
                    .append(" <span style='color:#7a8796'>+").append(time(behind)).append(" …</span>");
        }
        return html.toString();
    }

    private static String name(Player player, int place) {
        return "<b style='color:" + MultiplayerView.html(player.color()) + "'>" + place + ". " + player.name()
                + "</b>";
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
