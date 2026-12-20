package com.skidorientering.controllers;

import com.skidorientering.models.SkiingMode;
import com.skidorientering.models.gamepad.Gamepads;
import com.skidorientering.models.gamepad.Gamepads.Button;
import com.skidorientering.models.gamepad.Gamepads.Pad;
import com.skidorientering.views.RaceInputListener;
import com.skidorientering.views.Steering;

import java.util.Optional;

/**
 * One player's game controller, turned into the same steering as the keyboard gives: the held direction for
 * the free mode, and one-off presses for the rest. {@link #poll()} is called once a frame.
 *
 * <p>The buttons (a first version, to be tried out):</p>
 * <ul>
 *   <li>Left stick or D-pad: steer (free mode); left, right, up = the way at the next junction and down = turn
 *       around (trail mode).</li>
 *   <li>A: start and stop (trail mode).</li>
 *   <li>RB or RT: faster; LB or LT: slower.</li>
 *   <li>Y: start the course again.</li>
 * </ul>
 */
public final class GamepadPlayer implements Steering {
    /** The stick counts as pushed this far from the middle, from 0 to 1. */
    static final double STICK = 0.5;
    /** A trigger counts as pulled this far, from 0 to 1. */
    static final double TRIGGER = 0.5;
    /** How much one press changes the effort, in percent. */
    static final int EFFORT_STEP = 10;

    private final int padId;
    private RaceInputListener listener;
    private int directionX;
    private int directionY;
    private Pad last;
    private boolean connected = true;

    /**
     * @param padId the controller's id, see {@link Pad#id()}
     */
    public GamepadPlayer(int padId) {
        this.padId = padId;
    }

    /**
     * @param raceListener receives the one-off presses
     */
    public void setListener(RaceInputListener raceListener) {
        listener = raceListener;
    }

    /**
     * @return true if the controller was connected at the last {@link #poll()}
     */
    public boolean isConnected() {
        return connected;
    }

    /**
     * Reads the controller and sends the new presses to the listener.
     */
    public void poll() {
        Optional<Pad> read = Gamepads.get().pad(padId);
        connected = read.isPresent();
        if (read.isEmpty()) {
            directionX = 0;
            directionY = 0;
            last = null;
            return;
        }
        Pad pad = read.get();
        int x = direction(pad.isPressed(Button.DPAD_LEFT), pad.isPressed(Button.DPAD_RIGHT), pad.leftX());
        int y = direction(pad.isPressed(Button.DPAD_UP), pad.isPressed(Button.DPAD_DOWN), pad.leftY());
        // The first reading only shows what is already held (such as A, pressed to join): no presses yet.
        if (listener != null && last != null) {
            if (x != 0 && x != directionX) {
                listener.directionPressed(x, 0);
            }
            if (y != 0 && y != directionY && x == 0) {
                listener.directionPressed(0, y);
            }
            if (pressedNow(pad, Button.A)) {
                listener.stopOrGoRequested();
            }
            if (pressedNow(pad, Button.Y)) {
                listener.restartRequested();
            }
            if (pressedNow(pad, Button.RIGHT_BUMPER) || pulledNow(pad.rightTrigger(), last.rightTrigger())) {
                listener.effortChangeRequested(EFFORT_STEP);
            }
            if (pressedNow(pad, Button.LEFT_BUMPER) || pulledNow(pad.leftTrigger(), last.leftTrigger())) {
                listener.effortChangeRequested(-EFFORT_STEP);
            }
        }
        directionX = x;
        directionY = y;
        last = pad;
    }

    @Override
    public int getDirectionX() {
        return directionX;
    }

    @Override
    public int getDirectionY() {
        return directionY;
    }

    /**
     * The help texts at the bottom of the player's part of the screen.
     * @param mode how the skier is steered
     * @return the text before the start and the text while skiing
     */
    public static String[] help(SkiingMode mode) {
        if (mode == SkiingMode.TRAILS) {
            return new String[]{"Tryck A för att börja åka",
                "A stanna/åk  ·  ← → välj väg  ·  ↑ rakt fram  ·  ↓ vänd  ·  RB / LB fart  ·  Y börja om"};
        }
        return new String[]{"Styr med vänster spak för att börja åka",
            "Vänster spak eller styrkorset styr  ·  RB / LB fart  ·  Y börja om"};
    }

    /** -1, 0 or 1 from two buttons and a stick axis. */
    static int direction(boolean negative, boolean positive, double axis) {
        if (negative != positive) {
            return negative ? -1 : 1;
        }
        if (axis <= -STICK) {
            return -1;
        }
        return axis >= STICK ? 1 : 0;
    }

    private boolean pressedNow(Pad pad, Button button) {
        return pad.isPressed(button) && !last.isPressed(button);
    }

    private static boolean pulledNow(double now, double before) {
        return now >= TRIGGER && before < TRIGGER;
    }
}
