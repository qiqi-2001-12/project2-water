package com.hy.greenbuilding.event;

/** Actual water-unit control state read back from Modbus. */
public final class WaterUnitStateEvent {
    private final int power;
    private final int mode;

    public WaterUnitStateEvent(int power, int mode) {
        this.power = power;
        this.mode = mode;
    }

    public boolean isPowerOn() {
        return power != 0;
    }

    public int getPower() {
        return power;
    }

    public int getMode() {
        return mode;
    }
}
