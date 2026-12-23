package com.skidorientering.controllers;

import com.skidorientering.models.RaceProgress;
import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.Skier;
import com.skidorientering.models.SkiingMode;
import com.skidorientering.models.TrailAssist;
import com.skidorientering.models.TrailFollower;
import com.skidorientering.models.TrailRoutes;
import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.TrailGraph;
import com.skidorientering.models.erg.ErgReading;
import com.skidorientering.models.erg.ErgSettings;
import com.skidorientering.models.erg.ErgSource;
import com.skidorientering.models.erg.ErgAverage;
import com.skidorientering.models.erg.ErgBluetooth;
import com.skidorientering.models.erg.KeyboardErg;
import com.skidorientering.models.erg.NetworkErg;
import com.skidorientering.models.gamepad.Gamepads;
import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailType;
import com.skidorientering.views.AnalogSteering;
import com.skidorientering.views.RaceInputListener;
import com.skidorientering.views.RaceStatus;
import com.skidorientering.views.RaceView;
import com.skidorientering.views.Steering;
import com.skidorientering.views.SteeringInput;

import javax.swing.Timer;
import java.awt.geom.Point2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

/**
 * Runs the race on a real course map: reads the steering about 60 times a second, works out how fast the
 * skier goes on the trail and slope they are on, moves them and shows the result.
 *
 * <p>There are two ways to ski ({@link SkiingMode}):</p>
 * <ul>
 *   <li>Free: the player steers with the arrow keys and may cut across the terrain.</li>
 *   <li>Trails: the skier follows the green trails by itself, and faster. The space bar starts and stops
 *       the skier; left, right and up choose the way at the next junction, down turns around.</li>
 * </ul>
 *
 * <p>When the map has a course, the skier starts at the start triangle and must take the controls in order;
 * the race ends at the finish. Without a course the player can ski freely.</p>
 *
 * <p>The race clock can run faster than real time (the tempo), so a long course does not take an hour to
 * play. Speeds and the clock are always in race time, so the time at the end can be compared with the
 * real race. The clock runs from the first move to the finish, also while the skier stands still.</p>
 */
public final class RaceController implements RaceInputListener {
    /** A control or finish off the trails is taken this much (pixels) further away than the nearest trail. */
    private static final double OFF_TRAIL_MARGIN = 2;
    private static final int FRAME_MILLIS = 16;
    private static final int[] TEMPOS = {1, 2, 4, 8, 16};
    private static final int DEFAULT_TEMPO_INDEX = 2;
    /** Longer pauses than this (for example while the window is moved) do not move the skier. */
    private static final double MAX_FRAME_SECONDS = 0.1;
    /** How far to look for a trail from the start triangle in the trail mode, in pixels. */
    private static final double START_TRAIL_DISTANCE = 60;
    /** How smoothly the skier turns along a trail: the distance over which a turn is mostly done, in pixels. */
    private static final double TURN_PIXELS = 4;
    /** The effort at the start, in percent; it gives the normal speed. */
    private static final int NORMAL_EFFORT = 50;
    /** The race starts when the player pulls at least this fast, in m/s. */
    private static final double START_ERG_SPEED = 0.5;
    /** The skier is at a clicked place when this close, in map pixels. */
    private static final double ARRIVED_PIXELS = 1.5;
    /** How fast a game controller's right stick turns the map, at most, in radians per real second. */
    private static final double MAP_TURN_SPEED = Math.toRadians(150);
    /** With a game controller: how long a boost lasts, in real seconds. */
    static final double BOOST_SECONDS = 5;
    /** With a game controller: how long the boost takes to charge, in real seconds. */
    static final double BOOST_CHARGE_SECONDS = 30;
    /** With a game controller: the boost gives full gas and this much more speed. */
    static final double BOOST_FACTOR = 1.5;
    /** Everyone skis this much faster than the course's speeds say (10 %, then 3 % and then 5 % more), as in the web game. */
    static final double SPEED_FACTOR = 1.133 * 1.05;
    /** Sprints go this much faster still (5 %), as in the web game (SPRINT_SPEED in race.js). */
    static final double SPRINT_SPEED = 1.05;

    private final RaceSetup setup;
    private final SkiingMode mode;
    /** How quickly the drawn arrow turns after the skier's heading (see turnShownHeading): its time constant, s. */
    private static final double ARROW_SMOOTH_SECONDS = 0.18;
    /** A turn sharper than this, in radians (as turning back), is shown at once. */
    private static final double ARROW_SNAP = 2.4;
    /** The way the arrow is drawn, NaN until the first frame. */
    private double shownHeading = Double.NaN;
    /** The SkiErg settings, or null when the race is played on the keyboard. */
    private final ErgSettings erg;
    private final RaceView view;
    private final Steering input;
    private final Runnable onBack;
    private final Timer timer;
    private Skier skier;
    /** The controls taken so far, or null if the course could not be read from the map. */
    private RaceProgress progress;
    private TrailFollower follower;
    /** The ways along the trails to the controls, when the skier follows the trails; or null. */
    private TrailRoutes routes;
    /** Skiing freely, steering roughly along a trail follows it; null in the other modes. */
    private TrailAssist trailAssist;
    /** The direction the skier skis along the trail, in the trail mode. */
    private double trailHeading;
    /** In the trail mode: true while the skier skis, false when stopped with the space bar. */
    private boolean going;
    private TrailFollower.Stop trailStop = TrailFollower.Stop.NONE;
    private int tempoIndex = DEFAULT_TEMPO_INDEX;
    /**
     * How much of the skier's top speed is used, in percent. At {@value #NORMAL_EFFORT} % the skier goes at
     * the normal speed (as in the race, with the boost in {@link RaceSetup#SPEED_BOOST_PERCENT}); at 100 %
     * twice as fast.
     */
    private int effort = NORMAL_EFFORT;
    private boolean started;
    private long lastFrame;
    /** The SkiErg stand-in on the space bar, used only while no SkiErg is connected. */
    private KeyboardErg keyboardErg = new KeyboardErg();
    /** No speed: for a connected SkiErg whose readings cannot be heard. */
    private static final KeyboardErg STILL = new KeyboardErg();
    /** Readings from a real SkiErg, or null if not listening (only in the SkiErg mode). */
    private NetworkErg networkErg;
    private ErgReading ergReading = ErgReading.NONE;
    /** The SkiErg's speed over the last seconds: its own speed jumps too much during each pull. */
    private final ErgAverage ergAverage = new ErgAverage();
    /** Whether a SkiErg was connected at the last frame, so the help text follows when it changes. */
    private Boolean ergWasConnected;
    /** Where the player clicked to ski straight to, or null when the keys steer. */
    private MapPoint clickTarget;
    /** What was shown at the last frame. */
    private RaceStatus lastStatus;
    /** True while the skier waits for a start together with others: no moving, no clock. */
    private boolean waitingForStart;
    /** True while the race is paused, as when the menu is open: nothing moves and the clock stands still. */
    private boolean paused;
    /** How far the boost has charged, from 0 to 1. */
    private double boostCharge;
    /** How long the boost still lasts, in real seconds; 0 when it is off. */
    private double boostLeft;

    /**
     * Connects the race to its view and starts the game loop.
     * @param setup the course, map and speeds
     * @param mode how the skier is steered
     * @param view the race window
     * @param onBack called when the player wants to choose another course
     */
    public RaceController(RaceSetup setup, SkiingMode mode, RaceView view, Runnable onBack) {
        this(setup, mode, null, view, null, onBack);
    }

    /**
     * Connects a race steered with something other than the keyboard, such as a game controller, to its view
     * and starts the game loop. The one-off presses (stop and go, the way at the next junction, ...) are sent
     * to this controller as a {@link RaceInputListener}.
     * @param setup the course, map and speeds
     * @param mode how the skier is steered
     * @param view the race view
     * @param steering the held steering direction
     */
    public RaceController(RaceSetup setup, SkiingMode mode, RaceView view, Steering steering) {
        this(setup, mode, null, view, steering, () -> {
        });
    }

    /**
     * Connects a race skied with the SkiErg to its view and starts the game loop.
     * @param setup the course, map and speeds
     * @param erg the SkiErg settings
     * @param view the race window
     * @param onBack called when the player wants to choose another course
     */
    public RaceController(RaceSetup setup, ErgSettings erg, RaceView view, Runnable onBack) {
        this(setup, SkiingMode.TRAILS, erg, view, null, onBack);
    }

    private RaceController(RaceSetup setup, SkiingMode mode, ErgSettings erg, RaceView view, Steering steering,
                           Runnable onBack) {
        this.erg = erg;
        this.setup = setup;
        this.mode = mode;
        this.view = view;
        this.onBack = onBack;
        startOver();
        if (erg != null) {
            networkErg = NetworkErg.listen(NetworkErg.PORT).orElse(null);
        }
        if (steering != null) {
            this.input = steering;
        } else {
            this.input = new SteeringInput(view.getInputComponent(), this);
            view.setInputListener(this);
        }
        if (erg != null) {
            view.setLegFocus(true);
            updateErgHelp(System.nanoTime());
        } else if (mode == SkiingMode.TRAILS) {
            view.setHelp("Tryck på mellanslag för att börja åka  ·  ta kontrollerna i ordning",
                    "Mellanslag stanna/åk  ·  ← → välj väg i nästa korsning  ·  ↑ rakt fram  ·  ↓ vänd  ·  "
                            + "Q / E fart  ·  + / − tempo  ·  R börja om");
        } else {
            view.setHelp("Klicka på kartan dit du vill åka, eller tryck på en piltangent  ·  ta kontrollerna i ordning",
                    "Styr: klicka på kartan eller piltangenterna / W A S D  ·  Q / E fart  ·  + / − tempo  ·  "
                            + "R börja om  ·  scrolla för zoom");
        }
        timer = new Timer(FRAME_MILLIS, e -> tick());
        lastFrame = System.nanoTime();
        timer.start();
        showStatus(TrailType.NONE, Double.NaN);
    }

    private void tick() {
        long now = System.nanoTime();
        if (paused) {
            lastFrame = now;
            return;
        }
        double realSeconds = Math.min(MAX_FRAME_SECONDS, (now - lastFrame) / 1e9);
        lastFrame = now;
        // With the SkiErg the game runs in real time, so the skier moves exactly as far as the pulling says.
        double seconds = realSeconds * tempo();
        MapPoint at = skier.getPosition();
        TrailType trail = setup.terrain().trailAt(at.x(), at.y());
        // Skiing freely an open ski area (the green grid) is as fast as a wide trail; following the trails and
        // with the SkiErg the map is read as before.
        boolean free = input instanceof AnalogSteering || (erg == null && mode != SkiingMode.TRAILS);
        if (free) {
            trail = setup.terrain().freeSkiingAt(at.x(), at.y());
        }
        double grade;
        if (input instanceof AnalogSteering sticks) {
            view.turnMap(sticks.mapTurn() * MAP_TURN_SPEED * realSeconds);
            grade = skiWithSticks(sticks, at, trail, seconds, realSeconds);
        } else if (erg != null) {
            readTrailPad();
            grade = skiWithErg(at, seconds, now);
        } else if (mode == SkiingMode.TRAILS) {
            readTrailPad();
            grade = skiAlongTrail(at, trail, seconds);
        } else {
            grade = skiFreely(at, trail, seconds);
        }
        if (progress != null && started && !isFinished()) {
            progress.update(at, skier.getPosition(), skier.getRaceSeconds());
        }
        turnShownHeading(realSeconds);
        showStatus(trail, grade);
    }

    /**
     * The way the arrow points turns smoothly after the skier's heading. Along a trail the help that keeps one on
     * the trail nudges the heading this way and that, so drawn as it is the arrow would shake back and forth.
     * Turning back (more than {@value #ARROW_SNAP} radians) shows at once.
     */
    private void turnShownHeading(double realSeconds) {
        double target = skier.getHeading();
        if (Double.isNaN(shownHeading)) {
            shownHeading = target;
            return;
        }
        double diff = TrailFollower.angleBetween(shownHeading, target);
        double share = Math.abs(diff) > ARROW_SNAP ? 1 : 1 - Math.exp(-realSeconds / ARROW_SMOOTH_SECONDS);
        shownHeading += diff * share;
    }

    /**
     * The free mode: the keys steer, relative to the screen, or the skier goes straight to where the player
     * clicked on the map and stops there.
     */
    /** The direction steered, bent along the trail when steering roughly along one (see TrailAssist). */
    private double[] alongTrail(MapPoint at, double dirX, double dirY) {
        if (trailAssist == null || (dirX == 0 && dirY == 0)) {
            return new double[] {dirX, dirY};
        }
        return trailAssist.direction(at, dirX, dirY);
    }

    private double skiFreely(MapPoint at, TrailType trail, double seconds) {
        // The keys follow the screen, and the map may be turned: turn the direction onto the map.
        int keyX = input.getDirectionX();
        int keyY = input.getDirectionY();
        double turn = view.getMapTurn();
        double dirX = keyX * Math.cos(turn) - keyY * Math.sin(turn);
        double dirY = keyX * Math.sin(turn) + keyY * Math.cos(turn);
        if (keyX != 0 || keyY != 0) {
            // The keys take over from a click.
            setClickTarget(null);
            started = true;
        } else if (clickTarget != null) {
            double dx = clickTarget.x() - at.x();
            double dy = clickTarget.y() - at.y();
            double distance = Math.hypot(dx, dy);
            dirX = distance > 0 ? dx / distance : 0;
            dirY = distance > 0 ? dy / distance : 0;
        } else {
            dirX = 0;
            dirY = 0;
        }
        // Walking to a clicked point goes straight there; the keys get help to follow the trails.
        if (clickTarget == null) {
            double[] along = alongTrail(at, dirX, dirY);
            dirX = along[0];
            dirY = along[1];
        }
        double grade = gradeAt(at, dirX, dirY);
        if (started && !isFinished()) {
            double targetKmh = speed(trail, grade);
            skier.advance(dirX, dirY, targetKmh, seconds, setup.metersPerPixel(),
                    setup.map().getWidth(), setup.map().getHeight());
            if (clickTarget != null && passed(at, skier.getPosition(), clickTarget)) {
                // There: stop on the spot, as in a game where you click to walk.
                skier.moveTo(clickTarget, skier.getHeading(), 0);
                skier.halt();
                setClickTarget(null);
            }
        }
        return grade;
    }

    /**
     * The free mode with a game controller: the stick gives the way on the screen, the gas the speed and the
     * brake slows down. With the stick let go the skier keeps the heading, as on skis.
     */
    private double skiWithSticks(AnalogSteering sticks, MapPoint at, TrailType trail, double seconds,
                                 double realSeconds) {
        double stickX = sticks.stickX();
        double stickY = sticks.stickY();
        double dirX = 0;
        double dirY = 0;
        if (stickX != 0 || stickY != 0) {
            double turn = view.getMapTurn();
            dirX = stickX * Math.cos(turn) - stickY * Math.sin(turn);
            dirY = stickX * Math.sin(turn) + stickY * Math.cos(turn);
            double[] along = alongTrail(at, dirX, dirY);
            dirX = along[0];
            dirY = along[1];
        }
        double faceX = dirX != 0 || dirY != 0 ? dirX : Math.sin(skier.getHeading());
        double faceY = dirX != 0 || dirY != 0 ? dirY : -Math.cos(skier.getHeading());
        double grade = gradeAt(at, faceX, faceY);
        if (!started && !waitingForStart && sticks.throttle() > 0) {
            started = true;
        }
        boolean racing = started && !waitingForStart && !isFinished();
        // The boost charges while racing, is used up with A once full, and then charges again.
        if (sticks.takeBoostPress() && racing && boostCharge >= 1) {
            boostCharge = 0;
            boostLeft = BOOST_SECONDS;
        }
        if (boostLeft > 0) {
            boostLeft = Math.max(0, boostLeft - realSeconds);
        } else if (racing) {
            boostCharge = Math.min(1, boostCharge + realSeconds / BOOST_CHARGE_SECONDS);
        }
        if (started && !isFinished()) {
            double gas = boostLeft > 0 ? BOOST_FACTOR : sticks.throttle();
            skier.drive(dirX, dirY, speed(trail, grade) * gas, sticks.brake(), seconds,
                    setup.metersPerPixel(), setup.map().getWidth(), setup.map().getHeight());
        }
        return grade;
    }

    /**
     * Puts the skier back at the start to wait for a start together with others: nothing moves and the clock
     * stands still until {@link #go()}.
     */
    public void waitAtStart() {
        startOver();
        waitingForStart = true;
    }

    /**
     * Pauses the race or goes on with it: while paused nothing moves and the clock stands still.
     * @param pause true to pause
     */
    public void setPaused(boolean pause) {
        paused = pause;
    }

    /**
     * Starts the clock and lets the skier move, after {@link #waitAtStart()}.
     */
    public void go() {
        waitingForStart = false;
        started = true;
    }

    /** True if a step from {@code from} to {@code to} reaches or goes past the target. */
    private static boolean passed(MapPoint from, MapPoint to, MapPoint target) {
        double stepX = to.x() - from.x();
        double stepY = to.y() - from.y();
        double step = Math.hypot(stepX, stepY);
        double left = from.distanceTo(target);
        return left <= ARRIVED_PIXELS || (step > 0 && step >= left);
    }

    private void setClickTarget(MapPoint target) {
        clickTarget = target;
        view.setMoveTarget(target == null ? null : new Point2D.Double(target.x(), target.y()));
    }

    /**
     * The SkiErg: the skier follows the trails as in the trail mode, and the keys choose the way at the next
     * junction. The skier moves exactly as fast as the SkiErg says, made faster by the chosen boost; trails and
     * slopes do not change the speed: the pulling is the speed.
     */
    private double skiWithErg(MapPoint at, double seconds, long now) {
        updateErgHelp(now);
        if (ergConnected(now)) {
            ergReading = ergAverage.add(now, ergSource().read(now));
        } else {
            // The space bar already gives an even speed.
            ergAverage.clear();
            ergReading = ergSource().read(now);
        }
        if (!started && ergReading.metersPerSecond() >= START_ERG_SPEED) {
            started = true;
            going = true;
        }
        double kmh = erg.mapMetersPerSecond(ergReading.metersPerSecond()) * 3.6;
        return followTrail(at, seconds, skier.holdSpeed(kmh, seconds, setup.metersPerPixel()));
    }

    /** How many times faster than real time the race runs. */
    private int tempo() {
        return erg != null ? 1 : TEMPOS[tempoIndex];
    }

    /**
     * The SkiErg while one is connected, otherwise the space bar. With a SkiErg connected the space bar does
     * nothing: only pulling moves the skier.
     */
    private ErgSource ergSource() {
        long now = System.nanoTime();
        if (!ergConnected(now)) {
            return keyboardErg;
        }
        return networkErg != null ? networkErg : STILL;
    }

    /**
     * @return true if a SkiErg is connected over Bluetooth, or sends readings some other way
     */
    private boolean ergConnected(long now) {
        return ErgBluetooth.get().state() == ErgBluetooth.State.CONNECTED
                || networkErg != null && networkErg.isConnected(now);
    }

    /** A controller's right stick and buttons at the last frame, to count each push and press once. */
    private record PadBefore(String stick, Set<Gamepads.Button> pressed) {
    }

    private final Map<Integer, PadBefore> padsBefore = new HashMap<>();
    /** The right stick counts as pushed this far out, and as let go again this near the middle. */
    private static final double PAD_PUSH = 0.6;
    private static final double PAD_RELEASE = 0.35;

    /**
     * Choosing the way with an Xbox controller where the trails are followed (the SkiErg mode, and Följ
     * spåren), as in the web game: the right stick to the right = right in the next junction, to the left =
     * left, down = turn round, up = straight on; or the buttons Y = right, A = left, B = turn round, X = straight
     * on. Each push or press counts once; the first reading of a controller only finds it.
     */
    private void readTrailPad() {
        Map<Integer, PadBefore> now = new HashMap<>();
        for (Gamepads.Pad p : Gamepads.get().pads()) {
            PadBefore last = padsBefore.get(p.id());
            double length = Math.hypot(p.rightX(), p.rightY());
            if (last == null) {
                now.put(p.id(), new PadBefore(length >= PAD_RELEASE ? "held" : null, p.pressed()));
                continue;
            }
            String stick = last.stick() != null && length < PAD_RELEASE ? null : last.stick();
            String choice = null;
            if (stick == null && length >= PAD_PUSH) {
                stick = Math.abs(p.rightX()) >= Math.abs(p.rightY()) ? (p.rightX() > 0 ? "right" : "left")
                        : (p.rightY() > 0 ? "down" : "up");
                choice = stick;
            }
            if (p.isPressed(Gamepads.Button.Y) && !last.pressed().contains(Gamepads.Button.Y)) {
                choice = "right";
            }
            if (p.isPressed(Gamepads.Button.A) && !last.pressed().contains(Gamepads.Button.A)) {
                choice = "left";
            }
            if (p.isPressed(Gamepads.Button.B) && !last.pressed().contains(Gamepads.Button.B)) {
                choice = "down";
            }
            if (p.isPressed(Gamepads.Button.X) && !last.pressed().contains(Gamepads.Button.X)) {
                choice = "up";
            }
            if (choice != null) {
                switch (choice) {
                    case "right" -> directionPressed(1, 0);
                    case "left" -> directionPressed(-1, 0);
                    case "down" -> directionPressed(0, 1);
                    default -> directionPressed(0, -1);
                }
            }
            now.put(p.id(), new PadBefore(stick, p.pressed()));
        }
        padsBefore.clear();
        padsBefore.putAll(now);
    }

    /** Tells the player how to move: by pulling the SkiErg, or with the space bar when there is none. */
    private void updateErgHelp(long now) {
        boolean connected = ergConnected(now);
        if (ergWasConnected != null && ergWasConnected == connected) {
            return;
        }
        ergWasConnected = connected;
        String keys = "A / ← vänster och D / → höger i nästa korsning  ·  W / ↑ rakt fram  ·  S / ↓ vänd  ·  "
                + "R börja om  ·  Xbox: höger spak, eller Y höger · A vänster · B vänd";
        if (connected) {
            view.setHelp("SkiErg ansluten – dra i SkiErgen för att börja  ·  ta kontrollerna i ordning",
                    "Dra i SkiErgen för att åka  ·  " + keys);
        } else {
            view.setHelp("INGEN SKIERG ANSLUTEN – tryck på mellanslag för att åka (varje tryck = ett drag)",
                    "Ingen SkiErg: mellanslag = ett drag  ·  " + keys);
        }
    }

    /** What the SkiErg says, for the info box; empty when the SkiErg is not used. */
    private String ergText() {
        if (erg == null) {
            return "";
        }
        boolean real = ergConnected(System.nanoTime());
        String rate = ergReading.strokesPerMinute() > 0
                ? String.format(Locale.ROOT, " · %.0f drag/min", ergReading.strokesPerMinute()) : "";
        ErgReading onMap = new ErgReading(erg.mapMetersPerSecond(ergReading.metersPerSecond()), 0);
        String boost = erg.boostPercent() == 0 ? "" : " (+" + erg.boostPercent() + " %)";
        return (real ? "SkiErg " : "Ingen SkiErg – mellanslag ") + ergReading.paceText() + " /500 m" + rate
                + "\nPå kartan " + onMap.paceText() + " /500 m" + boost;
    }

    /**
     * The trail mode: the skier moves exactly along the trail network by itself while going, so no junction
     * can be missed whatever the speed.
     */
    private double skiAlongTrail(MapPoint at, TrailType trail, double seconds) {
        double grade = gradeAt(at, Math.sin(trailHeading), -Math.cos(trailHeading));
        if (!started || isFinished()) {
            return grade;
        }
        // Gaps in the trail lines (under the purple course lines) count as narrow trail.
        TrailType ground = trail == TrailType.NONE ? TrailType.NARROW : trail;
        double pixels = skier.changeSpeed(going ? speed(ground, grade) : 0, seconds, setup.metersPerPixel());
        return followTrail(at, seconds, pixels);
    }

    /**
     * Moves the skier a distance along the trails, through the junctions the player has chosen.
     * @return the slope the way the skier goes
     */
    private double followTrail(MapPoint at, double seconds, double pixels) {
        double grade = gradeAt(at, Math.sin(trailHeading), -Math.cos(trailHeading));
        if (!started || isFinished()) {
            return grade;
        }
        TrailFollower.Step step = follower.advance(pixels);
        if (step == null) {
            skier.halt();
            skier.moveTo(at, trailHeading, seconds);
            return grade;
        }
        trailStop = step.stop();
        if (trailStop != TrailFollower.Stop.NONE) {
            skier.halt();
        }
        // The arrow turns smoothly; the position follows the trail exactly.
        double moved = Math.max(pixels, 0.3);
        double turn = TrailFollower.angleBetween(trailHeading, step.heading());
        if (trailStop == TrailFollower.Stop.NONE || Math.abs(turn) < Math.PI / 2) {
            trailHeading += turn * (1 - Math.exp(-moved / TURN_PIXELS));
        }
        skier.moveTo(step.position(), trailHeading, seconds);
        return grade;
    }

    private double speed(TrailType trail, double grade) {
        return setup.speeds().speedKmh(trail, Double.isNaN(grade) ? 0 : grade) * SPEED_FACTOR * mode.getSpeedFactor()
                * distanceFactor() * effort / (double) NORMAL_EFFORT;
    }

    /** Sprints go {@link #SPRINT_SPEED} faster, in every mode, as in the web game. */
    private double distanceFactor() {
        return setup.course() != null && "Sprint".equals(setup.course().distanceDisplayName()) ? SPRINT_SPEED : 1;
    }

    /** The slope in the given direction, or the way the skier faces when not steering. */
    private double gradeAt(MapPoint at, double dirX, double dirY) {
        if (setup.elevation() == null) {
            return Double.NaN;
        }
        double dx = dirX;
        double dy = dirY;
        if (dx == 0 && dy == 0) {
            dx = Math.sin(skier.getHeading());
            dy = -Math.cos(skier.getHeading());
        }
        return setup.elevation().gradeAt(at.x(), at.y(), dx, dy);
    }

    /**
     * Stops the game loop, without telling anyone: for when several races are stopped at once.
     */
    public void stop() {
        timer.stop();
        if (networkErg != null) {
            networkErg.close();
        }
    }

    /**
     * @return what was shown at the last frame: the time, the controls taken, whether the skier is in the finish
     */
    public RaceStatus status() {
        return lastStatus;
    }

    private void showStatus(TrailType trail, double grade) {
        MapPoint at = skier.getPosition();
        List<Point2D> tail = skier.getTail().stream()
                .map(p -> (Point2D) new Point2D.Double(p.position().x(), p.position().y()))
                .toList();
        double heading = Double.isNaN(shownHeading) ? skier.getHeading() : shownHeading;
        lastStatus = new RaceStatus(new Point2D.Double(at.x(), at.y()), heading, tail,
                skier.getRaceSeconds(), isFinished() ? 0 : skier.getSpeedKmh(), trail.getDisplayName(), grade,
                tempo(), started, progress == null ? List.of() : progress.getPunchTimes(),
                isFinished(), notice(),
                input instanceof AnalogSteering sticks ? (int) Math.round(sticks.throttle() * 100) : effort,
                ergText(), input instanceof AnalogSteering ? boostCharge : Double.NaN, boostLeft > 0);
        if (erg != null) {
            showLegRoute();
        }
        view.update(lastStatus);
    }

    /**
     * With a SkiErg: tells the view a way along the trails to the next control, so it is always seen, and when
     * no junction is left before the control, a way on to the one after.
     */
    private void showLegRoute() {
        CourseLayout layout = setup.layout();
        if (routes == null || layout == null || progress == null || follower.getEdge() < 0) {
            view.setLegRoute(List.of(), List.of(), false);
            return;
        }
        int leg = Math.min(progress.getNextIndex(), layout.controls().size());
        MapPoint to = leg < layout.controls().size() ? layout.controls().get(leg) : layout.finish();
        TrailRoutes.Route way = routes.route(routes.field(leg, to), follower.getEdge(),
                follower.getDistanceOnEdge(), follower.isForward(), layout.controlRadius());
        if (way == null) {
            view.setLegRoute(List.of(), List.of(), false);
            return;
        }
        boolean clear = way.ahead() && !way.junction();
        List<Point2D> next = List.of();
        if (clear && leg < layout.controls().size()) {
            MapPoint after = leg + 1 < layout.controls().size() ? layout.controls().get(leg + 1) : layout.finish();
            TrailGraph.Place atControl = routes.nearest(to);
            TrailRoutes.Route on = atControl == null ? null : routes.route(routes.field(leg + 1, after),
                    atControl.edge(), atControl.distance(), null, layout.controlRadius());
            if (on != null) {
                next = points(on.points());
            }
        }
        view.setLegRoute(points(way.points()), next, clear);
    }

    private static List<Point2D> points(List<MapPoint> points) {
        return points.stream().map(p -> (Point2D) new Point2D.Double(p.x(), p.y())).toList();
    }

    /** What the player needs to know right now in the trail mode. */
    private String notice() {
        if (mode != SkiingMode.TRAILS || !started || isFinished()) {
            return "";
        }
        // With a game controller the buttons are named instead of the keys.
        boolean keys = input instanceof SteeringInput;
        if (!going) {
            return keys ? "Stannad – tryck på mellanslag för att åka vidare" : "Stannad – tryck A för att åka vidare";
        }
        return switch (trailStop) {
            case TRAIL_ENDS -> keys ? "Spåret tar slut – tryck ↓ eller S för att vända"
                    : "Spåret tar slut – tryck ned för att vända";
            case CHOOSE_WAY -> keys ? "Korsning – välj ← vänster eller → höger" : "Korsning – välj vänster eller höger";
            case NONE -> follower.getPlanned() == TrailFollower.Turn.NONE ? ""
                    : "Nästa korsning: " + follower.getPlanned().getDisplayName();
        };
    }

    private boolean isFinished() {
        return progress != null && progress.isFinished();
    }

    /** Puts the skier back at the start, facing the first control, with no controls taken. */
    private void startOver() {
        double heading = setup.layout() != null ? setup.layout().startHeading() : 0;
        MapPoint start = setup.start();
        follower = new TrailFollower(setup.trailGraph());
        shownHeading = Double.NaN;
        trailAssist = mode == SkiingMode.FREE && setup.trailGraph() != null && setup.trailGraph().edgeCount() > 0
                ? new TrailAssist(setup.trailGraph(), setup.metersPerPixel()) : null;
        trailStop = TrailFollower.Stop.NONE;
        if (mode == SkiingMode.TRAILS) {
            TrailFollower.Step onTrail = follower.start(start, heading);
            if (onTrail != null && onTrail.position().distanceTo(start) <= START_TRAIL_DISTANCE) {
                start = onTrail.position();
            }
        }
        skier = new Skier(start, heading);
        // Along the trails a control or the finish off them is taken from the nearest place on the trails.
        routes = null;
        double[] radii = null;
        CourseLayout layout = setup.layout();
        if (mode == SkiingMode.TRAILS && layout != null && follower.getEdge() >= 0) {
            routes = new TrailRoutes(setup.trailGraph(), follower.getEdge());
            int stops = layout.controls().size() + 1;
            radii = new double[stops];
            for (int i = 0; i < stops; i++) {
                boolean finish = i == layout.controls().size();
                MapPoint p = finish ? layout.finish() : layout.controls().get(i);
                double usual = (finish ? layout.finishRadius() : layout.controlRadius()) * RaceProgress.PUNCH_SHARE;
                TrailGraph.Place place = routes.nearest(p);
                radii[i] = place != null && place.gap() > usual ? place.gap() + OFF_TRAIL_MARGIN : usual;
            }
        }
        progress = layout != null ? new RaceProgress(layout, radii) : null;
        trailHeading = heading;
        keyboardErg = new KeyboardErg();
        ergReading = ErgReading.NONE;
        ergAverage.clear();
        effort = NORMAL_EFFORT;
        boostCharge = 0;
        boostLeft = 0;
        setClickTarget(null);
        going = false;
        started = false;
    }

    @Override
    public void fasterRequested() {
        tempoIndex = Math.min(TEMPOS.length - 1, tempoIndex + 1);
    }

    @Override
    public void slowerRequested() {
        tempoIndex = Math.max(0, tempoIndex - 1);
    }

    @Override
    public void restartRequested() {
        startOver();
    }

    @Override
    public void backRequested() {
        timer.stop();
        if (networkErg != null) {
            networkErg.close();
        }
        onBack.run();
        view.close();
    }

    @Override
    public void effortRequested(int percent) {
        if (erg != null) {
            return;
        }
        effort = Math.max(0, Math.min(100, percent));
    }

    @Override
    public void effortChangeRequested(int percent) {
        effortRequested(effort + percent);
    }

    @Override
    public void stopOrGoRequested() {
        if (erg != null) {
            long now = System.nanoTime();
            // With a SkiErg connected, only pulling moves the skier.
            if (!ergConnected(now)) {
                keyboardErg.pull(now);
            }
            return;
        }
        if (mode != SkiingMode.TRAILS || isFinished()) {
            return;
        }
        going = !going;
        started = true;
    }

    @Override
    public void directionPressed(int dx, int dy) {
        if (mode != SkiingMode.TRAILS || isFinished()) {
            return;
        }
        // The same side twice in a row: the second trail that way, in a junction of five ways.
        TrailFollower.Turn planned = follower.getPlanned();
        if (dx < 0) {
            follower.plan(planned == TrailFollower.Turn.LEFT || planned == TrailFollower.Turn.LEFT2
                    ? TrailFollower.Turn.LEFT2 : TrailFollower.Turn.LEFT);
        } else if (dx > 0) {
            follower.plan(planned == TrailFollower.Turn.RIGHT || planned == TrailFollower.Turn.RIGHT2
                    ? TrailFollower.Turn.RIGHT2 : TrailFollower.Turn.RIGHT);
        } else if (dy < 0) {
            follower.plan(TrailFollower.Turn.STRAIGHT);
        } else if (dy > 0) {
            trailHeading += Math.PI;
            follower.turnAround();
            trailStop = TrailFollower.Stop.NONE;
        }
    }

    @Override
    public void mapClicked(double x, double y) {
        if (mode == SkiingMode.TRAILS || isFinished()) {
            return;
        }
        double clampedX = Math.max(0, Math.min(setup.map().getWidth() - 1, x));
        double clampedY = Math.max(0, Math.min(setup.map().getHeight() - 1, y));
        setClickTarget(new MapPoint(clampedX, clampedY));
        if (erg == null) {
            started = true;
        }
    }
}
