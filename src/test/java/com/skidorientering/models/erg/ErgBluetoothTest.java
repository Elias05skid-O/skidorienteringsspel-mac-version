package com.skidorientering.models.erg;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErgBluetoothTest {
    @Test
    void tellsWhenTheBluetoothSupportIsMissing() {
        assertEquals(ErgBluetooth.NEEDS_SUPPORT, ErgBluetooth.explain("ModuleNotFoundError: No module named 'bleak'"));
    }

    @Test
    void tellsHowToTurnOnBluetooth() {
        assertTrue(ErgBluetooth.explain("BleakError: Bluetooth device is turned off").contains("avstängt"));
        assertTrue(ErgBluetooth.explain("BleakError: BLE is not authorized").contains("Systeminställningar"));
    }

    @Test
    void keepsOtherProblemsAsTheyAre() {
        assertEquals("TimeoutError: ", ErgBluetooth.explain("TimeoutError: "));
    }
}
