package com.skidorientering.controllers;

import com.skidorientering.models.gamepad.Gamepads;
import com.skidorientering.models.gamepad.Gamepads.Button;
import com.skidorientering.models.gamepad.Gamepads.Pad;
import com.skidorientering.views.AnalogSteering;

/**
 * One player's game controller, read once a frame with {@link #poll()}, as steering for the free mode.
 *
 * <ul>
 *   <li>Left stick (or the D-pad): the way to ski, on the screen.</li>
 *   <li>Right stick sideways: turns the map.</li>
 *   <li>RT: gas, more the harder it is pressed; LT: brake, the same way.</li>
 *   <li>A: boost, once it has charged.</li>
 *   <li>The menu button (☰): the menu, where up, down and A choose and B closes.</li>
 * </ul>
 */
public final class GamepadPlayer implements AnalogSteering {
    /** A stick closer to the middle than this counts as let go: sticks seldom rest exactly in the middle. */
    static final double STICK_DEAD_ZONE = 0.25;
    /** A trigger pressed less than this counts as let go. */
    static final double TRIGGER_DEAD_ZONE = 0.05;
    /** In the menu, a stick or trigger counts as pushed this far, from 0 to 1. */
    static final double MENU_PUSH = 0.5;

    private final int padId;
    private Pad pad;
    private Pad last;
    private boolean gated;
    /** A was pressed and the race has not taken the press yet. */
    private boolean boostPress;

    /**
     * @param padId the controller's id, see {@link Pad#id()}
     */
    public GamepadPlayer(int padId) {
        this.padId = padId;
    }

    /**
     * Reads the controller.
     */
    public void poll() {
        last = pad;
        pad = Gamepads.get().pad(padId).orElse(null);
        // Kept until the race takes it: the race reads at its own pace, so no press is lost or counted twice.
        if (pad != null && last != null && !gated && pad.isPressed(Button.A) && !last.isPressed(Button.A)) {
            boostPress = true;
        }
    }

    /**
     * @param button a button
     * @return true if it was pressed since the last {@link #poll()}
     */
    public boolean pressed(Button button) {
        return pad != null && last != null && pad.isPressed(button) && !last.isPressed(button);
    }

    /**
     * @return true if any button or trigger was pressed since the last {@link #poll()}
     */
    public boolean anyPressed() {
        if (pad == null || last == null) {
            return false;
        }
        boolean button = pad.pressed().stream().anyMatch(b -> !last.isPressed(b));
        boolean trigger = pad.leftTrigger() >= MENU_PUSH && last.leftTrigger() < MENU_PUSH
                || pad.rightTrigger() >= MENU_PUSH && last.rightTrigger() < MENU_PUSH;
        return button || trigger;
    }

    /**
     * @return -1 if the stick or D-pad was pushed up since the last {@link #poll()}, 1 if down, else 0
     */
    public int menuStep() {
        if (pad == null || last == null) {
            return 0;
        }
        int now = vertical(pad);
        return now != vertical(last) ? now : 0;
    }

    /** Up (-1), down (1) or neither (0) on the D-pad or the left stick. */
    private static int vertical(Pad p) {
        if (p.isPressed(Button.DPAD_UP) != p.isPressed(Button.DPAD_DOWN)) {
            return p.isPressed(Button.DPAD_UP) ? -1 : 1;
        }
        return p.leftY() <= -MENU_PUSH ? -1 : p.leftY() >= MENU_PUSH ? 1 : 0;
    }

    @Override
    public boolean takeBoostPress() {
        boolean pressed = boostPress && !gated;
        boostPress = false;
        return pressed;
    }

    /**
     * While gated, as before the start, the controller gives no steering, gas or brake.
     * @param closed true to gate it
     */
    public void setGated(boolean closed) {
        gated = closed;
    }

    /**
     * @return true if the controller was connected at the last {@link #poll()}
     */
    public boolean isConnected() {
        return pad != null;
    }

    /**
     * @return true if the menu button was pressed since the last {@link #poll()}
     */
    public boolean menuPressed() {
        return pad != null && last != null && pad.isPressed(Button.MENU) && !last.isPressed(Button.MENU);
    }

    @Override
    public double stickX() {
        return stick()[0];
    }

    @Override
    public double stickY() {
        return stick()[1];
    }

    @Override
    public double throttle() {
        return pad == null || gated ? 0 : trigger(pad.rightTrigger());
    }

    @Override
    public double brake() {
        return pad == null || gated ? 0 : trigger(pad.leftTrigger());
    }

    @Override
    public double mapTurn() {
        return pad == null ? 0 : axis(pad.rightX());
    }

    /** The way to ski: the left stick, or the D-pad while the stick is let go. */
    private double[] stick() {
        if (pad == null || gated) {
            return new double[]{0, 0};
        }
        double x = pad.leftX();
        double y = pad.leftY();
        double length = Math.hypot(x, y);
        if (length >= STICK_DEAD_ZONE) {
            double scaled = Math.min(1, (length - STICK_DEAD_ZONE) / (1 - STICK_DEAD_ZONE));
            return new double[]{x / length * scaled, y / length * scaled};
        }
        int padX = (pad.isPressed(Button.DPAD_RIGHT) ? 1 : 0) - (pad.isPressed(Button.DPAD_LEFT) ? 1 : 0);
        int padY = (pad.isPressed(Button.DPAD_DOWN) ? 1 : 0) - (pad.isPressed(Button.DPAD_UP) ? 1 : 0);
        double padLength = Math.hypot(padX, padY);
        return padLength == 0 ? new double[]{0, 0} : new double[]{padX / padLength, padY / padLength};
    }

    /** A stick axis with the dead zone taken away, from -1 to 1. */
    static double axis(double value) {
        double size = Math.abs(value);
        if (size < STICK_DEAD_ZONE) {
            return 0;
        }
        return Math.signum(value) * Math.min(1, (size - STICK_DEAD_ZONE) / (1 - STICK_DEAD_ZONE));
    }

    /** A trigger with the dead zone taken away, from 0 to 1. */
    static double trigger(double value) {
        return value < TRIGGER_DEAD_ZONE ? 0 : Math.min(1, (value - TRIGGER_DEAD_ZONE) / (1 - TRIGGER_DEAD_ZONE));
    }

}
