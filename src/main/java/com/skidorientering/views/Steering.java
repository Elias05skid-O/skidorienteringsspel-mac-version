package com.skidorientering.views;

/**
 * Which way the player holds the steering right now: the arrow keys, or a stick on a game controller.
 * Directions follow the screen.
 */
public interface Steering {
    /**
     * @return -1 to steer left, 1 to steer right, 0 for neither
     */
    int getDirectionX();

    /**
     * @return -1 to steer up, 1 to steer down, 0 for neither
     */
    int getDirectionY();
}
