package com.skidorientering.views;

/**
 * Receives the one-off key presses in the race on a real map. Steering is read with
 * {@link SteeringInput#getDirectionX()} and {@link SteeringInput#getDirectionY()} instead.
 */
public interface RaceInputListener {
    /** The player wants the race clock to run faster. */
    void fasterRequested();

    /** The player wants the race clock to run slower. */
    void slowerRequested();

    /** The player wants to start over from the start. */
    void restartRequested();

    /** The player wants to go back and choose another course. */
    void backRequested();

    /** The player pressed the space bar: start or stop the skier. */
    void stopOrGoRequested();

    /**
     * The player pressed a steering key, once (not again while it is held down).
     * @param dx -1 for left, 1 for right, 0 for neither
     * @param dy -1 for up, 1 for down, 0 for neither
     */
    void directionPressed(int dx, int dy);

    /**
     * The player wants to use more or less of the skier's speed.
     * @param percent how much, from 0 to 100
     */
    void effortRequested(int percent);

    /**
     * The player wants to use a bit more or less of the skier's speed.
     * @param percent how much to add, negative to take away
     */
    void effortChangeRequested(int percent);

    /**
     * The player clicked on the map, to ski straight there.
     * @param x the place on the map, in map pixels from the left edge
     * @param y the place on the map, in map pixels from the top edge
     */
    void mapClicked(double x, double y);
}
