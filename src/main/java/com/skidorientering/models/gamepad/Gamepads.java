package com.skidorientering.models.gamepad;

import com.studiohartman.jamepad.Configuration;
import com.studiohartman.jamepad.ControllerAxis;
import com.studiohartman.jamepad.ControllerButton;
import com.studiohartman.jamepad.ControllerIndex;
import com.studiohartman.jamepad.ControllerManager;
import com.studiohartman.jamepad.ControllerUnpluggedException;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The game controllers (Xbox controllers and others) connected to the computer, read with SDL through the
 * Jamepad library.
 *
 * <p>SDL is only used from one background thread, which reads the controllers about 100 times a second and
 * publishes what it read as an unchangeable list ({@link #pads()}), so any thread can look at it.</p>
 */
public final class Gamepads {
    /** At most this many controllers are read. */
    public static final int MAX_PADS = 8;
    /** How often the controllers are read, in milliseconds. */
    private static final int READ_MILLIS = 10;
    /** Extra controller mappings on the classpath; SDL's own already cover Xbox controllers. */
    private static final String MAPPINGS = "/kontroller/gamecontrollerdb.txt";

    private static Gamepads instance;

    private volatile List<Pad> pads = List.of();
    private volatile String problem;
    private volatile boolean ready;

    /** A button on the controller, named as on an Xbox controller. */
    public enum Button {
        A, B, X, Y, LEFT_BUMPER, RIGHT_BUMPER, VIEW, MENU, LEFT_STICK, RIGHT_STICK,
        DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT
    }

    /**
     * One controller as it was at the last reading.
     * @param id stays the same as long as the controller is connected, also if others are connected or not
     * @param name the controller's name, such as "Xbox Wireless Controller"
     * @param pressed the buttons held down
     * @param leftX the left stick sideways, from -1 (left) to 1 (right)
     * @param leftY the left stick up and down, from -1 (up) to 1 (down)
     * @param rightX the right stick sideways, from -1 (left) to 1 (right)
     * @param rightY the right stick up and down, from -1 (up) to 1 (down)
     * @param leftTrigger the left trigger, from 0 to 1
     * @param rightTrigger the right trigger, from 0 to 1
     */
    public record Pad(int id, String name, Set<Button> pressed, double leftX, double leftY, double rightX,
                      double rightY, double leftTrigger, double rightTrigger) {
        /**
         * Makes an unchangeable copy of the buttons.
         */
        public Pad {
            pressed = pressed.isEmpty() ? Set.of() : Set.copyOf(pressed);
        }

        /**
         * @param button a button
         * @return true if it is held down
         */
        public boolean isPressed(Button button) {
            return pressed.contains(button);
        }
    }

    private Gamepads() {
    }

    /**
     * @return the controllers, started the first time this is called
     */
    public static synchronized Gamepads get() {
        if (instance == null) {
            instance = new Gamepads();
            Thread reader = new Thread(instance::run, "kontroller");
            reader.setDaemon(true);
            reader.start();
        }
        return instance;
    }

    /**
     * @return the connected controllers, at most {@value #MAX_PADS}, in the order SDL found them
     */
    public List<Pad> pads() {
        return pads;
    }

    /**
     * @param id a controller's id
     * @return the controller, if it is still connected
     */
    public Optional<Pad> pad(int id) {
        return pads.stream().filter(p -> p.id() == id).findFirst();
    }

    /**
     * @return why the controllers cannot be read, in Swedish, or null if they can
     */
    public String problem() {
        return problem;
    }

    /**
     * @return true once the controllers have been read at least once
     */
    public boolean isReady() {
        return ready;
    }

    private void run() {
        ControllerManager manager;
        try {
            Configuration configuration = new Configuration();
            configuration.maxNumControllers = MAX_PADS;
            manager = new ControllerManager(configuration, MAPPINGS);
            manager.initSDLGamepad();
        } catch (Throwable e) {
            // A missing or broken native library: the rest of the game still works.
            problem = "Kan inte läsa spelkontroller på den här datorn (" + e.getMessage() + ")";
            System.err.println("Varning: " + problem);
            ready = true;
            return;
        }
        while (true) {
            try {
                manager.update();
                pads = read(manager);
            } catch (RuntimeException e) {
                System.err.println("Varning: kunde inte läsa kontrollerna: " + e);
            }
            ready = true;
            try {
                Thread.sleep(READ_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                manager.quitSDLGamepad();
                return;
            }
        }
    }

    private static List<Pad> read(ControllerManager manager) {
        List<Pad> found = new ArrayList<>();
        for (int i = 0; i < MAX_PADS; i++) {
            ControllerIndex c = manager.getControllerIndex(i);
            if (!c.isConnected()) {
                continue;
            }
            try {
                EnumSet<Button> pressed = EnumSet.noneOf(Button.class);
                for (Button b : Button.values()) {
                    if (c.isButtonPressed(sdl(b))) {
                        pressed.add(b);
                    }
                }
                found.add(new Pad(c.getDeviceInstanceID(), c.getName(), pressed,
                        c.getAxisState(ControllerAxis.LEFTX), c.getAxisState(ControllerAxis.LEFTY),
                        c.getAxisState(ControllerAxis.RIGHTX), c.getAxisState(ControllerAxis.RIGHTY),
                        c.getAxisState(ControllerAxis.TRIGGERLEFT), c.getAxisState(ControllerAxis.TRIGGERRIGHT)));
            } catch (ControllerUnpluggedException e) {
                // Unplugged while being read: it is left out until it comes back.
            }
        }
        return List.copyOf(found);
    }

    private static ControllerButton sdl(Button b) {
        return switch (b) {
            case A -> ControllerButton.A;
            case B -> ControllerButton.B;
            case X -> ControllerButton.X;
            case Y -> ControllerButton.Y;
            case LEFT_BUMPER -> ControllerButton.LEFTBUMPER;
            case RIGHT_BUMPER -> ControllerButton.RIGHTBUMPER;
            case VIEW -> ControllerButton.BACK;
            case MENU -> ControllerButton.START;
            case LEFT_STICK -> ControllerButton.LEFTSTICK;
            case RIGHT_STICK -> ControllerButton.RIGHTSTICK;
            case DPAD_UP -> ControllerButton.DPAD_UP;
            case DPAD_DOWN -> ControllerButton.DPAD_DOWN;
            case DPAD_LEFT -> ControllerButton.DPAD_LEFT;
            case DPAD_RIGHT -> ControllerButton.DPAD_RIGHT;
        };
    }
}
