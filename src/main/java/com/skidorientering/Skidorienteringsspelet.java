package com.skidorientering;

import com.skidorientering.controllers.MultiplayerRace;
import com.skidorientering.controllers.RaceController;
import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.CourseCheck;
import com.skidorientering.models.CourseInfo;
import com.skidorientering.models.GameMode;
import com.skidorientering.models.RaceProgress;
import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.SkiingMode;
import com.skidorientering.models.erg.ErgBluetooth;
import com.skidorientering.models.erg.ErgSettings;
import com.skidorientering.models.gamepad.Gamepads;
import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.views.ChoiceView;
import com.skidorientering.views.ControllerLobbyView;
import com.skidorientering.views.CourseSelectView;
import com.skidorientering.views.LoadingView;
import com.skidorientering.views.RaceView;
import com.skidorientering.views.StartView;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.geom.Point2D;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Starts the ski orienteering game. Run this file to play.
 *
 * <p>The game opens on the start screen, then the player chooses a course and skis it on the real map.</p>
 */
public final class Skidorienteringsspelet {
    /** The courses that can be skied; checked in the background while the start screen is shown. */
    private static CompletableFuture<CourseCatalog> courses;
    private static volatile int coursesChecked;
    private static volatile int coursesTotal;
    /** The game controllers that joined the last race with several players, so they join again. */
    private static List<Integer> lastPads = List.of();

    private Skidorienteringsspelet() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Starts the game.
     * @param args not used
     */
    public static void main(final String... args) {
        if (java.util.Arrays.asList(args).contains("--kontrollera")) {
            selfCheck();
            return;
        }
        logToFileInApp();
        ExecutorService background = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "banor");
            thread.setDaemon(true);
            return thread;
        });
        courses = CompletableFuture.supplyAsync(() -> CourseCheck.playable(CourseCatalog.loadFromClasspath(),
                (done, total) -> {
                    coursesChecked = done;
                    coursesTotal = total;
                }), background);
        SwingUtilities.invokeLater(Skidorienteringsspelet::showStartScreen);
    }

    /**
     * Runs {@code show} with the courses that can be skied, once they have been checked. The first time the
     * game runs this takes a while, so a window tells the player what is going on.
     */
    private static void withCourses(Consumer<CourseCatalog> show) {
        Consumer<CourseCatalog> showOrComplain = catalog -> {
            if (catalog != null) {
                show.accept(catalog);
                return;
            }
            // Over the full-screen window, so the message is not hidden behind it.
            Window shown = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getFullScreenWindow();
            JOptionPane.showMessageDialog(shown, "Kunde inte läsa in banorna. Vad som gick fel står i\n"
                    + Path.of(System.getProperty("user.home"), ".skidorienteringsspelet", "logg.txt"),
                    "Fel", JOptionPane.ERROR_MESSAGE);
            showStartScreen();
        };
        if (courses.isDone()) {
            showOrComplain.accept(playableCourses());
            return;
        }
        LoadingView loading = new LoadingView("Läser in banorna");
        Timer timer = new Timer(200, e -> loading.setProgress(coursesChecked, coursesTotal,
                coursesTotal == 0 ? "Letar efter kartor" : coursesChecked + " av " + coursesTotal
                        + " banor kontrollerade (bara första gången)"));
        timer.start();
        loading.show();
        courses.whenComplete((result, problem) -> SwingUtilities.invokeLater(() -> {
            timer.stop();
            showOrComplain.accept(playableCourses());
            loading.close();
        }));
    }

    /**
     * The checked courses, or all of them if the check failed. If even the courses cannot be read, the player
     * is told so, and the game goes back to the start screen.
     */
    private static CourseCatalog playableCourses() {
        try {
            return courses.join();
        } catch (CompletionException e) {
            System.err.println("Kunde inte kontrollera banorna: " + e.getCause());
            e.getCause().printStackTrace();
        }
        try {
            return CourseCatalog.loadFromClasspath();
        } catch (RuntimeException e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Checks, without opening a window, that the built game can read its courses and load one, then quits:
     * {@code Skidorienteringsspelet.app/Contents/MacOS/Skidorienteringsspelet --kontrollera}. Exits with 1 on a
     * problem.
     */
    private static void selfCheck() {
        try {
            CourseCatalog catalog = CourseCatalog.loadFromClasspath();
            System.out.println("Version " + AppInfo.version() + ": " + catalog.getCourses().size() + " banor");
            if (catalog.getCourses().isEmpty()) {
                throw new IllegalStateException("inga banor hittades");
            }
            CourseInfo first = catalog.getCourses().getFirst();
            RaceSetup setup = RaceSetup.load(first);
            System.out.println("Laddade " + first.displayName() + " (" + first.dateDisplayName() + "): "
                    + (setup.layout() == null ? "ingen bana" : setup.layout().controls().size() + " kontroller"));
            // The game controllers are read with native code, which must load inside the app too.
            Gamepads pads = Gamepads.get();
            long until = System.currentTimeMillis() + 5000;
            while (!pads.isReady() && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            if (!pads.isReady() || pads.problem() != null) {
                throw new IllegalStateException(pads.isReady() ? pads.problem() : "spelkontrollerna startade inte");
            }
            System.out.println("Spelkontroller: " + pads.pads().size() + " anslutna");
            System.out.println("OK");
            System.exit(0);
        } catch (IOException | RuntimeException | InterruptedException e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * When the game runs as an app it has no Terminal: what it writes goes to a log file instead, so a problem
     * can be found afterwards. Run with {@code java -jar} or from the editor, it writes to the Terminal as usual.
     */
    private static void logToFileInApp() {
        if (System.getProperty("jpackage.app-version") == null) {
            return;
        }
        try {
            Path folder = Path.of(System.getProperty("user.home"), ".skidorienteringsspelet");
            Files.createDirectories(folder);
            Path log = folder.resolve("logg.txt");
            PrintStream out = new PrintStream(new FileOutputStream(log.toFile(), false), true,
                    StandardCharsets.UTF_8);
            System.setOut(out);
            System.setErr(out);
            System.out.println("Skidorienteringsspelet " + AppInfo.version() + ", " + java.time.LocalDateTime.now());
        } catch (IOException e) {
            // Without a log file the game is played as usual.
        }
    }

    /**
     * Shows the welcome screen where the player chooses how to play.
     */
    private static void showStartScreen() {
        new StartView(Skidorienteringsspelet::onModeSelected).show();
    }

    /**
     * Continues in the mode the player picked on the welcome screen.
     * @param mode the chosen game mode
     */
    private static void onModeSelected(GameMode mode) {
        switch (mode) {
            case KEYBOARD -> showPlayChoice();
            case SKIERG -> showErgCourseSelection();
            default -> throw new IllegalArgumentException("Unknown game mode: " + mode);
        }
    }

    /**
     * Asks whether to play alone or against others.
     */
    private static void showPlayChoice() {
        new ChoiceView("Spela som spel", "Vill du spela själv eller mot andra?", List.of(
                new ChoiceView.Choice("Spela själv", "fri åkning eller följ spåren, med tangentbord och mus",
                        Skidorienteringsspelet::showCourseSelection),
                new ChoiceView.Choice("Spela mot andra", "flerspelarläge",
                        Skidorienteringsspelet::showMultiplayerChoice)),
                Skidorienteringsspelet::showStartScreen).show();
    }

    /**
     * The multiplayer modes.
     */
    private static void showMultiplayerChoice() {
        new ChoiceView("Flerspelarläge", "Hur vill ni spela?", List.of(
                new ChoiceView.Choice("Spela flera med kontroller", "1–4 Xbox-kontroller, skärmen delas",
                        Skidorienteringsspelet::showControllerCourseSelection),
                new ChoiceView.Choice("Spela flera på håll", "kommer snart", null)),
                Skidorienteringsspelet::showPlayChoice).show();
    }

    /**
     * Shows the screen where the player chooses which course to ski alone.
     */
    private static void showCourseSelection() {
        withCourses(catalog -> new CourseSelectView(catalog, Skidorienteringsspelet::startCourse,
                Skidorienteringsspelet::showPlayChoice).show());
    }

    /**
     * Shows the screen where the players choose which course to ski with game controllers.
     */
    private static void showControllerCourseSelection() {
        withCourses(catalog -> CourseSelectView.forControllers(catalog, Skidorienteringsspelet::showControllerLobby,
                Skidorienteringsspelet::showMultiplayerChoice).show());
    }

    /**
     * Shows the screen where the player chooses which course to ski with the SkiErg, and the SkiErg settings.
     */
    private static void showErgCourseSelection() {
        withCourses(catalog -> CourseSelectView.forSkiErg(catalog, Skidorienteringsspelet::startErgCourse,
                Skidorienteringsspelet::showStartScreen).show());
    }

    /**
     * Starts the race on the chosen course, played on the keyboard.
     * @param course the course the player picked
     * @param mode how the player wants to steer
     */
    private static void startCourse(CourseInfo course, SkiingMode mode) {
        loadThen(course, Skidorienteringsspelet::showCourseSelection, setup -> {
            RaceView view = createView(course, setup, setup.speeds().sourceDescription());
            new RaceController(setup, mode, view, Skidorienteringsspelet::showCourseSelection);
            view.show();
        });
    }

    /**
     * Shows the screen where the players connect their game controllers before a race on the chosen course.
     * @param course the course the players picked
     */
    private static void showControllerLobby(CourseInfo course) {
        new ControllerLobbyView(course.displayName(), lastPads,
                players -> startMultiplayer(course, players),
                Skidorienteringsspelet::showControllerCourseSelection).show();
    }

    /**
     * Starts a race with several players with game controllers, in a split screen.
     * @param course the course the players picked
     * @param players the players who joined
     */
    private static void startMultiplayer(CourseInfo course, List<ControllerLobbyView.Player> players) {
        lastPads = players.stream().map(ControllerLobbyView.Player::padId).toList();
        loadThen(course, () -> showControllerLobby(course), setup -> {
            List<RaceView> views = new ArrayList<>();
            for (ControllerLobbyView.Player player : players) {
                RaceView view = RaceView.forPlayer(player.name(), player.color(), setup.map(),
                        setup.speeds().sourceDescription());
                prepareView(view, course, setup);
                views.add(view);
            }
            new MultiplayerRace(course.displayName(), course.roundAndDateDisplayName(), setup, players, views,
                    Skidorienteringsspelet::showControllerCourseSelection).show();
        });
    }

    /**
     * Starts the race on the chosen course, skied with the SkiErg.
     * @param course the course the player picked
     * @param erg the SkiErg settings
     */
    private static void startErgCourse(CourseInfo course, ErgSettings erg) {
        loadThen(course, Skidorienteringsspelet::showErgCourseSelection, setup -> {
            boolean connected = ErgBluetooth.get().state() == ErgBluetooth.State.CONNECTED;
            RaceView view = createView(course, setup,
                    connected ? "Fart från SkiErgen" : "Ingen SkiErg – fart från mellanslag");
            new RaceController(setup, erg, view, Skidorienteringsspelet::showErgCourseSelection);
            view.show();
        });
    }

    /**
     * Loads the course in the background while a window says so, then starts the race on the event dispatch
     * thread. If the course cannot be opened, the player is told and goes back.
     */
    private static void loadThen(CourseInfo course, Runnable back, Consumer<RaceSetup> start) {
        LoadingView loading = new LoadingView("Läser in kartan");
        loading.setText(course.displayName());
        loading.show();
        CompletableFuture.supplyAsync(() -> {
            try {
                return RaceSetup.load(course);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }).whenComplete((setup, problem) -> SwingUtilities.invokeLater(() -> {
            if (problem == null) {
                start.accept(setup);
                loading.close();
                return;
            }
            Throwable cause = problem instanceof CompletionException && problem.getCause() != null
                    ? problem.getCause() : problem;
            System.err.println("Kunde inte öppna " + course.displayName() + ": " + cause);
            // Over the full-screen window, so the message is not hidden behind it.
            Window shown = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getFullScreenWindow();
            JOptionPane.showMessageDialog(shown, "Kunde inte öppna kartan:\n" + cause.getMessage(),
                    "Fel", JOptionPane.ERROR_MESSAGE);
            back.run();
            loading.close();
        }));
    }

    /** The race window with the course drawn on the map. */
    private static RaceView createView(CourseInfo course, RaceSetup setup, String speedSource) {
        RaceView view = new RaceView(course.displayName(), course.roundAndDateDisplayName(), setup.map(),
                speedSource);
        prepareView(view, course, setup);
        return view;
    }

    /** Draws the course on the view's map, and loads the sharper map in the background. */
    private static void prepareView(RaceView view, CourseInfo course, RaceSetup setup) {
        // The sharper map takes a few seconds to make: the race starts without it.
        Thread sharper = new Thread(() -> {
            try {
                CourseCatalog.loadDetail(course).ifPresent(d ->
                        SwingUtilities.invokeLater(() -> view.showDetail(d.image(), d.scale())));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                System.err.println("Varning: ingen skarpare karta: " + e.getMessage());
            }
        }, "skarpare-karta");
        sharper.setDaemon(true);
        sharper.start();
        CourseLayout layout = setup.layout();
        if (layout != null) {
            view.showCourse(toPoint(layout.start()), layout.controls().stream().map(Skidorienteringsspelet::toPoint)
                    .toList(), toPoint(layout.finish()), layout.controlRadius(), layout.finishRadius(),
                    layout.joinedLegs(), RaceProgress.PUNCH_SHARE);
        } else {
            view.showCourseProblem(setup.layoutProblem());
        }
    }

    private static Point2D toPoint(MapPoint p) {
        return new Point2D.Double(p.x(), p.y());
    }
}
