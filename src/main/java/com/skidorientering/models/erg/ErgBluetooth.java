package com.skidorientering.models.erg;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The Bluetooth connection to a Concept2 SkiErg (its PM5 monitor). Java cannot use Bluetooth Low Energy by
 * itself, so a small Python program does the talking ({@code skierg/skierg_bridge.py}, with the Python library
 * {@code bleak}). The game starts it, reads what it reports line by line, and the program sends the speed to
 * the game the usual way ({@link NetworkErg}).
 *
 * <p>There is one connection for the whole game, kept while the player moves between screens and races. The
 * monitor last connected to is remembered, and connected to again by itself the next time. The connection
 * comes back by itself if the monitor drops out.</p>
 *
 * <p>With the system property {@code skierg.demo=true} a made-up SkiErg is used, to try the game without one.</p>
 */
public final class ErgBluetooth {
    /** How the connection is. */
    public enum State {
        /** No monitor chosen, or the player disconnected. */
        DISCONNECTED,
        /** Looking for the chosen monitor and connecting to it. */
        CONNECTING,
        /** Connected: the speed comes from the SkiErg. */
        CONNECTED,
        /** The chosen monitor could not be found; still trying. */
        NOT_FOUND
    }

    /**
     * A monitor found nearby.
     * @param id what the computer calls it
     * @param name its name, such as "PM5 430123456 Ski"
     * @param signal the signal strength in dBm: -50 is strong, -90 weak
     */
    public record Device(String id, String name, int signal) {
    }

    /** How a search ended. */
    public interface ScanListener {
        /**
         * @param device a monitor found, called once for each
         */
        void found(Device device);

        /**
         * The search is over.
         * @param problem what went wrong, in words for the player, or null if nothing did
         */
        void done(String problem);
    }

    /** What the player is told when the Python library for Bluetooth is missing. */
    public static final String NEEDS_SUPPORT = "Bluetooth-stödet är inte installerat";
    private static final Path SETTINGS = Path.of(System.getProperty("user.home"), ".skidorienteringsspelet",
            "skierg.properties");
    private static final boolean DEMO = Boolean.getBoolean("skierg.demo");
    private static final double SCAN_SECONDS = 8;
    /** A reading older than this, in seconds, is not shown any more. */
    private static final double READING_SECONDS = 3;
    private static final ErgBluetooth INSTANCE = new ErgBluetooth();

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile State state = State.DISCONNECTED;
    private volatile Device device;
    private volatile String problem;
    private volatile ErgReading reading = ErgReading.NONE;
    private volatile long readingNanos;
    private Process connection;
    /** Guards the search for Python, which can take a while, apart from the connection. */
    private final Object pythonLock = new Object();
    private String python;
    private boolean pythonSearched;
    private boolean pythonHasBleak;
    private Path script;

    private ErgBluetooth() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::stopConnection));
    }

    /**
     * @return the connection of the game
     */
    public static ErgBluetooth get() {
        return INSTANCE;
    }

    // ---------------------------------------------------------------- state

    /**
     * @param listener told, on any thread, whenever the state, the monitor or the reading changes
     */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * @param listener no longer told
     */
    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    /**
     * @return how the connection is
     */
    public State state() {
        return state;
    }

    /**
     * @return the chosen monitor, or empty if none
     */
    public Optional<Device> device() {
        return Optional.ofNullable(device);
    }

    /**
     * @return what went wrong last, in words for the player, or empty
     */
    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    /**
     * @return the latest reading from the SkiErg, or {@link ErgReading#NONE} if there is none just now
     */
    public ErgReading reading() {
        return state == State.CONNECTED && (System.nanoTime() - readingNanos) / 1e9 <= READING_SECONDS
                ? reading : ErgReading.NONE;
    }

    /**
     * @return the monitor connected to last time, if any
     */
    public Optional<Device> remembered() {
        Properties saved = new Properties();
        if (Files.isRegularFile(SETTINGS)) {
            try (Reader in = Files.newBufferedReader(SETTINGS, StandardCharsets.UTF_8)) {
                saved.load(in);
            } catch (IOException e) {
                return Optional.empty();
            }
        }
        String id = saved.getProperty("id");
        return id == null || id.isBlank() ? Optional.empty()
                : Optional.of(new Device(id, saved.getProperty("name", "SkiErg"), 0));
    }

    private void remember(Device chosen) {
        Properties saved = new Properties();
        saved.setProperty("id", chosen.id());
        saved.setProperty("name", chosen.name());
        try {
            Files.createDirectories(SETTINGS.getParent());
            try (Writer out = Files.newBufferedWriter(SETTINGS, StandardCharsets.UTF_8)) {
                saved.store(out, "SkiErgen som spelet ansluter till");
            }
        } catch (IOException e) {
            System.err.println("Varning: kunde inte spara " + SETTINGS + ": " + e.getMessage());
        }
    }

    private void changed() {
        for (Runnable listener : listeners) {
            listener.run();
        }
    }

    // ---------------------------------------------------------------- Python

    /**
     * @return true if Python and its Bluetooth library are there, so the game can connect. Takes a moment the
     *     first time: call it off the event dispatch thread.
     */
    public boolean hasSupport() {
        synchronized (pythonLock) {
            return DEMO || python().isPresent() && pythonHasBleak;
        }
    }

    /**
     * @return true if Python is there, so the Bluetooth support can be installed
     */
    public boolean hasPython() {
        return DEMO || python().isPresent();
    }

    /**
     * Installs the Python library for Bluetooth ({@code bleak}) for this user. Takes up to a minute or two:
     * call it off the event dispatch thread.
     * @param progress told each line pip writes
     * @return empty if it worked, or what went wrong in words for the player
     */
    public Optional<String> installSupport(Consumer<String> progress) {
        Optional<String> found = python();
        if (found.isEmpty()) {
            return Optional.of("Python 3 hittades inte. Installera det från python.org och starta om spelet.");
        }
        List<String> lines = new ArrayList<>();
        try {
            Process pip = new ProcessBuilder(found.get(), "-m", "pip", "install", "--user", "--upgrade", "bleak")
                    .redirectErrorStream(true).start();
            pip.getOutputStream().close();
            try (BufferedReader in = reader(pip.getInputStream())) {
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    lines.add(line);
                    progress.accept(line);
                }
            }
            int code = pip.waitFor();
            if (code == 0 && hasBleak(found.get())) {
                synchronized (pythonLock) {
                    python = found.get();
                    pythonHasBleak = true;
                }
                return Optional.empty();
            }
            String last = lines.isEmpty() ? "" : lines.getLast();
            if (String.join("\n", lines).contains("externally-managed-environment")) {
                return Optional.of("Den här Python-installationen tillåter inte att spelet installerar saker. "
                        + "Kör i Terminalen: python3 -m pip install --user --break-system-packages bleak");
            }
            return Optional.of("Installationen misslyckades: " + last);
        } catch (IOException e) {
            return Optional.of("Installationen misslyckades: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.of("Installationen avbröts");
        }
    }

    /**
     * The Python 3 to use: the first that has bleak, else the first that runs. Looked for again until one with
     * bleak is found, so an installation made meanwhile counts.
     */
    private Optional<String> python() {
        synchronized (pythonLock) {
            return searchPython();
        }
    }

    private Optional<String> searchPython() {
        if (!pythonSearched || (python != null && !pythonHasBleak)) {
            pythonSearched = true;
            List<String> working = new ArrayList<>();
            for (String candidate : pythonCandidates()) {
                if (!working.contains(candidate) && runs(candidate, "import sys; assert sys.version_info[0] == 3")) {
                    working.add(candidate);
                }
            }
            Optional<String> withBleak = working.stream().filter(this::hasBleak).findFirst();
            pythonHasBleak = withBleak.isPresent();
            python = withBleak.orElse(working.isEmpty() ? null : working.getFirst());
        }
        return Optional.ofNullable(python);
    }

    /**
     * Where Python 3 usually is. On a Mac, apps started from the Dock do not get the Terminal's search path,
     * so the usual places are tried first. Apple's own /usr/bin/python3 only counts if the developer tools are
     * installed: otherwise running it opens a window asking to install them.
     */
    private static List<String> pythonCandidates() {
        List<String> candidates = new ArrayList<>(List.of(
                "/Library/Frameworks/Python.framework/Versions/Current/bin/python3",
                "/opt/homebrew/bin/python3",
                "/usr/local/bin/python3"));
        String path = System.getenv("PATH");
        if (path != null) {
            for (String folder : path.split(java.io.File.pathSeparator)) {
                for (String name : List.of("python3", "python3.exe", "python.exe")) {
                    Path file = Path.of(folder, name);
                    if (Files.isExecutable(file) && !folder.equals("/usr/bin")) {
                        candidates.add(file.toString());
                    }
                }
            }
        }
        boolean appleTools = Files.isDirectory(Path.of("/Library/Developer/CommandLineTools/usr/bin"))
                || Files.isDirectory(Path.of("/Applications/Xcode.app"));
        boolean mac = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
        if (!mac || appleTools) {
            candidates.add("/usr/bin/python3");
        }
        candidates.removeIf(c -> c.startsWith("/") && !Files.isExecutable(Path.of(c)));
        return candidates;
    }

    private boolean hasBleak(String candidate) {
        return runs(candidate, "import bleak");
    }

    private static boolean runs(String candidate, String code) {
        try {
            Process process = new ProcessBuilder(candidate, "-c", code).redirectErrorStream(true).start();
            process.getOutputStream().close();
            process.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The Python program, copied out of the game to a file Python can run. */
    private synchronized Path script() throws IOException {
        if (script == null) {
            try (InputStream in = ErgBluetooth.class.getResourceAsStream("/skierg/skierg_bridge.py")) {
                if (in == null) {
                    throw new IOException("skierg_bridge.py saknas i spelet");
                }
                Path file = Files.createTempFile("skierg_bridge", ".py");
                Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
                file.toFile().deleteOnExit();
                script = file;
            }
        }
        return script;
    }

    private Process startBridge(String... arguments) throws IOException {
        List<String> command = new ArrayList<>();
        String found = DEMO ? python().orElse("python3") : python().orElseThrow(
                () -> new IOException("Python 3 hittades inte"));
        command.add(found);
        command.add("-u");
        command.add(script().toString());
        command.addAll(List.of(arguments));
        if (DEMO) {
            command.add("--demo");
        }
        // Standard in stays open: the program stops by itself when the game closes it.
        return new ProcessBuilder(command).redirectErrorStream(true).start();
    }

    private static BufferedReader reader(InputStream in) {
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- searching and connecting

    /**
     * Looks for monitors nearby for a few seconds, on a thread of its own.
     * @param listener told about each monitor found, and when the search is over, on that thread
     * @return the search, which can be stopped with {@link Process#destroy()}, or empty if it could not start
     *     (then {@code done} has been told why)
     */
    public Optional<Process> scan(ScanListener listener) {
        Process search;
        try {
            search = startBridge("scan", "--seconds", String.valueOf(SCAN_SECONDS));
        } catch (IOException e) {
            listener.done(explain(e.getMessage()));
            return Optional.empty();
        }
        Thread thread = new Thread(() -> {
            List<String> other = new ArrayList<>();
            String error = null;
            boolean done = false;
            try (BufferedReader in = reader(search.getInputStream())) {
                for (String line = in.readLine(); line != null; line = in.readLine()) {
                    if (line.startsWith("FOUND ")) {
                        String[] parts = line.substring(6).split("\t");
                        int signal = parts.length > 2 ? parseInt(parts[2]) : 0;
                        listener.found(new Device(parts[0], parts.length > 1 ? parts[1] : "PM5", signal));
                    } else if (line.startsWith("ERROR ")) {
                        error = line.substring(6);
                    } else if (line.equals("DONE")) {
                        done = true;
                    } else {
                        other.add(line);
                    }
                }
                int code = search.waitFor();
                if (error == null && !done && code != 0 && code != 143) {
                    error = crashText(code, other);
                }
            } catch (IOException e) {
                error = e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            listener.done(error == null ? null : explain(error));
        }, "SkiErg-sökning");
        thread.setDaemon(true);
        thread.start();
        return Optional.of(search);
    }

    /**
     * Connects to a monitor, on a thread of its own, and remembers it for next time. Any earlier connection
     * is closed first.
     * @param chosen the monitor
     */
    public synchronized void connect(Device chosen) {
        stopConnection();
        device = chosen;
        problem = null;
        state = State.CONNECTING;
        remember(chosen);
        changed();
        Process process;
        try {
            process = startBridge("connect", chosen.id());
        } catch (IOException e) {
            problem = explain(e.getMessage());
            state = State.DISCONNECTED;
            changed();
            return;
        }
        connection = process;
        Thread thread = new Thread(() -> follow(process), "SkiErg");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Like {@link #connect}, but returns at once: for the event dispatch thread.
     * @param chosen the monitor
     */
    public void connectLater(Device chosen) {
        device = chosen;
        problem = null;
        state = State.CONNECTING;
        changed();
        runLater(() -> connect(chosen));
    }

    /** Like {@link #disconnect}, but returns at once: for the event dispatch thread. */
    public void disconnectLater() {
        state = State.DISCONNECTED;
        problem = null;
        changed();
        runLater(this::disconnect);
    }

    /** Connecting and disconnecting, one at a time and in the order asked for. */
    private static final java.util.concurrent.ExecutorService LATER =
            java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "SkiErg");
                thread.setDaemon(true);
                return thread;
            });

    private static void runLater(Runnable task) {
        LATER.execute(task);
    }

    /**
     * Connects to the monitor of last time, if there is one and the game can use Bluetooth, unless already
     * connected or connecting. Call it off the event dispatch thread.
     */
    public void reconnect() {
        if (state != State.DISCONNECTED) {
            return;
        }
        Optional<Device> last = remembered();
        if (last.isPresent() && hasSupport()) {
            connect(last.get());
        }
    }

    /** Closes the connection; the speed then comes from the space bar. */
    public synchronized void disconnect() {
        stopConnection();
        state = State.DISCONNECTED;
        problem = null;
        changed();
    }

    private synchronized void stopConnection() {
        if (connection != null) {
            connection.destroy();
            connection = null;
        }
    }

    /** Reads what the connection reports, until it ends. */
    private void follow(Process process) {
        List<String> other = new ArrayList<>();
        try (BufferedReader in = reader(process.getInputStream())) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (!isCurrent(process)) {
                    return;
                }
                if (line.startsWith("STATUS ")) {
                    String status = line.substring(7);
                    if (status.startsWith("connected")) {
                        state = State.CONNECTED;
                        problem = null;
                    } else if (status.equals("notfound")) {
                        state = State.NOT_FOUND;
                    } else {
                        state = State.CONNECTING;
                    }
                } else if (line.startsWith("DATA ")) {
                    String[] parts = line.substring(5).split(" ");
                    reading = new ErgReading(parseDouble(parts[0]), parts.length > 1 ? parseDouble(parts[1]) : 0);
                    readingNanos = System.nanoTime();
                } else if (line.startsWith("ERROR ")) {
                    problem = explain(line.substring(6));
                } else {
                    other.add(line);
                }
                changed();
            }
            int code = process.waitFor();
            if (isCurrent(process)) {
                problem = problem != null ? problem : crashText(code, other);
                state = State.DISCONNECTED;
                changed();
            }
        } catch (IOException e) {
            if (isCurrent(process)) {
                problem = e.getMessage();
                state = State.DISCONNECTED;
                changed();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized boolean isCurrent(Process process) {
        return connection == process;
    }

    /** Why the program stopped, when it did not say. */
    private static String crashText(int code, List<String> output) {
        if (code == 134 || code == 137 || code == 9 || code == 6) {
            return "Datorn stoppade Bluetooth för spelet. På en Mac: öppna Systeminställningar → Integritet och "
                    + "säkerhet → Bluetooth och slå på det för programmet du startar spelet från (till exempel "
                    + "IntelliJ IDEA eller Terminal). Starta sedan om spelet.";
        }
        String last = output.isEmpty() ? "" : ": " + output.getLast();
        return "Bluetooth-programmet stängdes (kod " + code + ")" + last;
    }

    /** The program's own words for a problem, made into something the player can act on. */
    static String explain(String error) {
        String lower = error.toLowerCase(Locale.ROOT);
        if (lower.contains("no module named") && lower.contains("bleak")) {
            return NEEDS_SUPPORT;
        }
        if (lower.contains("python 3 hittades inte")) {
            return "Python 3 hittades inte. Installera det från python.org och starta om spelet.";
        }
        if (lower.contains("unauthorized") || lower.contains("not authorized") || lower.contains("denied")) {
            return "Spelet har inte fått använda Bluetooth. På en Mac: öppna Systeminställningar → Integritet och "
                    + "säkerhet → Bluetooth och slå på det för programmet du startar spelet från.";
        }
        if (lower.contains("turned off") || lower.contains("powered off") || lower.contains("not available")) {
            return "Bluetooth är avstängt på datorn. Slå på det och försök igen.";
        }
        return error;
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double parseDouble(String text) {
        try {
            return Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
