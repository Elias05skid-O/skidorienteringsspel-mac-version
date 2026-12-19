package com.skidorientering.models.erg;

/** Where the pulling speed comes from: a real SkiErg, or a stand-in on the keyboard. */
public interface ErgSource extends AutoCloseable {
    /**
     * @param nowNanos the time now, from {@link System#nanoTime()}
     * @return what the SkiErg says right now
     */
    ErgReading read(long nowNanos);

    /**
     * @param nowNanos the time now, from {@link System#nanoTime()}
     * @return true if the source is giving readings right now
     */
    boolean isConnected(long nowNanos);

    /** Stops listening. */
    @Override
    void close();
}
