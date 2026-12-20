package com.skidorientering.views;

import javax.swing.JComponent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Reads the keyboard in the race on a real map. The skier is steered with either the arrow keys or
 * W, A, S and D, and both work at the same time. Two keys together, like up and right, steer diagonally.
 * Q and E, or the number keys, set how much of the skier's speed is used.
 */
public final class SteeringInput implements Steering {
    /** How much Q and E change the speed, in percent. */
    private static final int EFFORT_STEP = 10;

    private final Set<Integer> pressed = new HashSet<>();

    /**
     * Starts listening to the keyboard.
     * @param component the component that has keyboard focus during the race
     * @param listener receives the one-off key presses
     */
    public SteeringInput(JComponent component, RaceInputListener listener) {
        Objects.requireNonNull(listener);
        component.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                boolean first = pressed.add(e.getKeyCode());
                if (first) {
                    switch (e.getKeyCode()) {
                        case KeyEvent.VK_SPACE -> listener.stopOrGoRequested();
                        case KeyEvent.VK_LEFT, KeyEvent.VK_A -> listener.directionPressed(-1, 0);
                        case KeyEvent.VK_RIGHT, KeyEvent.VK_D -> listener.directionPressed(1, 0);
                        case KeyEvent.VK_UP, KeyEvent.VK_W -> listener.directionPressed(0, -1);
                        case KeyEvent.VK_DOWN, KeyEvent.VK_S -> listener.directionPressed(0, 1);
                        default -> {
                        }
                    }
                }
                // Q and E change the speed in steps; they repeat while held down. 1-9 and 0 set it directly.
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_Q) {
                    listener.effortChangeRequested(-EFFORT_STEP);
                } else if (code == KeyEvent.VK_E) {
                    listener.effortChangeRequested(EFFORT_STEP);
                } else if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_9) {
                    listener.effortRequested((code - KeyEvent.VK_0) * 10);
                } else if (code >= KeyEvent.VK_NUMPAD1 && code <= KeyEvent.VK_NUMPAD9) {
                    listener.effortRequested((code - KeyEvent.VK_NUMPAD0) * 10);
                } else if (code == KeyEvent.VK_0 || code == KeyEvent.VK_NUMPAD0) {
                    listener.effortRequested(100);
                }
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_R -> listener.restartRequested();
                    case KeyEvent.VK_ESCAPE -> listener.backRequested();
                    case KeyEvent.VK_ADD -> listener.fasterRequested();
                    case KeyEvent.VK_SUBTRACT -> listener.slowerRequested();
                    default -> {
                    }
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                pressed.remove(e.getKeyCode());
            }

            @Override
            public void keyTyped(KeyEvent e) {
                // + and - sit on different keys on different keyboards, so look at the character typed.
                // The number pad keys are handled in keyPressed.
                if (e.getKeyLocation() == KeyEvent.KEY_LOCATION_NUMPAD) {
                    return;
                }
                if (e.getKeyChar() == '+') {
                    listener.fasterRequested();
                } else if (e.getKeyChar() == '-') {
                    listener.slowerRequested();
                }
            }
        });
        component.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                pressed.clear();
            }
        });
    }

    /**
     * @return -1 to steer left, 1 to steer right, 0 for neither
     */
    @Override
    public int getDirectionX() {
        return held(KeyEvent.VK_RIGHT, KeyEvent.VK_D) - held(KeyEvent.VK_LEFT, KeyEvent.VK_A);
    }

    /**
     * @return -1 to steer up, 1 to steer down, 0 for neither
     */
    @Override
    public int getDirectionY() {
        return held(KeyEvent.VK_DOWN, KeyEvent.VK_S) - held(KeyEvent.VK_UP, KeyEvent.VK_W);
    }

    private int held(int arrow, int letter) {
        return pressed.contains(arrow) || pressed.contains(letter) ? 1 : 0;
    }
}
