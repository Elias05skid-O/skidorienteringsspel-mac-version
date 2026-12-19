package com.skidorientering.models.erg;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ErgAverageTest {
    private static final long FRAME = 16_666_667L;

    @Test
    void evensOutTheJumpsWithinEachPull() {
        ErgAverage average = new ErgAverage();
        ErgReading result = ErgReading.NONE;
        // Pulls every 1.5 s: 6 m/s for half a second, then 3 m/s: 4 m/s on average.
        for (int frame = 0; frame < 60 * 9; frame++) {
            double second = frame / 60.0 % 1.5;
            result = average.add(frame * FRAME, new ErgReading(second < 0.5 ? 6 : 3, 40));
        }
        assertEquals(4.0, result.metersPerSecond(), 0.1);
        assertEquals(40, result.strokesPerMinute());
    }

    @Test
    void leavesOutImpossibleReadings() {
        ErgAverage average = new ErgAverage();
        ErgReading result = ErgReading.NONE;
        for (int frame = 0; frame < 60 * 4; frame++) {
            double speed = frame % 30 == 0 ? 27.8 : 4.2;
            result = average.add(frame * FRAME, new ErgReading(speed, 38));
        }
        assertEquals(4.2, result.metersPerSecond(), 0.01);
    }

    @Test
    void slowsDownOverThreeSecondsAfterThePullingStops() {
        ErgAverage average = new ErgAverage();
        long frame = 0;
        for (; frame < 60 * 5; frame++) {
            average.add(frame * FRAME, new ErgReading(4, 40));
        }
        ErgReading halfway = ErgReading.NONE;
        for (int i = 0; i < 90; i++, frame++) {
            halfway = average.add(frame * FRAME, ErgReading.NONE);
        }
        assertEquals(2.0, halfway.metersPerSecond(), 0.1);
        ErgReading after = ErgReading.NONE;
        for (int i = 0; i < 120; i++, frame++) {
            after = average.add(frame * FRAME, ErgReading.NONE);
        }
        assertEquals(0, after.metersPerSecond());
    }
}
