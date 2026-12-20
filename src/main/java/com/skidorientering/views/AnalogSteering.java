package com.skidorientering.views;

/**
 * Steering with sticks and triggers, as on a game controller: a direction that can point anywhere, a gas and
 * a brake that can be pressed part of the way, and a stick that turns the map.
 */
public interface AnalogSteering extends Steering {
    /**
     * @return the wanted direction sideways on the screen, from -1 (left) to 1 (right); 0 with the stick still
     */
    double stickX();

    /**
     * @return the wanted direction up and down on the screen, from -1 (up) to 1 (down); 0 with the stick still
     */
    double stickY();

    /**
     * @return how much gas is given, from 0 to 1
     */
    double throttle();

    /**
     * @return how hard the skier brakes, from 0 to 1
     */
    double brake();

    /**
     * @return how fast the map should turn, from -1 (to the left) to 1 (to the right)
     */
    double mapTurn();

    /**
     * @return true once for each press on the boost button since the last call
     */
    boolean takeBoostPress();

    @Override
    default int getDirectionX() {
        return (int) Math.signum(stickX());
    }

    @Override
    default int getDirectionY() {
        return (int) Math.signum(stickY());
    }
}
