package com.hy.greenbuilding.mqtt;

import com.hy.greenbuilding.modbus.ModbusRegisterValueStore;
import com.hy.greenbuilding.modbus.ModbusRtuManager;
import com.hy.greenbuilding.modbus.WaterUnitRegisterMap;

import java.util.Map;

/** Selects water telemetry at publish time, after legacy serial callbacks have updated topics. */
final class WaterUnitCloudBridge {
    // Settings refresh every minute; HS itself is sent once per 25-second topic rotation.
    private static final long MAX_SAMPLE_AGE_MS = 90000L;

    private WaterUnitCloudBridge() {
    }

    static boolean isEnabled() {
        return ModbusRtuManager.getInstance().isCommunicationEnabled();
    }

    static Map<Integer, Integer> snapshot() {
        return ModbusRegisterValueStore.getInstance().snapshotRecent(MAX_SAMPLE_AGE_MS);
    }

    static void updateTopics(Map<Integer, Integer> values, HFTopic hf, HXTopic hx) {
        hx.setOutTermChoice((byte) WaterUnitCloudMapper.OUTSIDE_TYPE);
        // These slots belong to the outdoor source; clear old samples even when it goes offline.
        hx.setSuctionTemp(0);
        hx.setDefrostSignal(0);
        hx.setFanSpeed(0);
        hx.setElectricExpansion(0);
        if (!WaterUnitCloudMapper.hasStatus(values)) {
            return;
        }
        int mode = WaterUnitCloudMapper.legacyMode(values);
        hf.setSwitchStatus((byte) (mode == 0 ? 0 : 1));
        hf.setAirConditionMode((byte) mode);
        hf.setHotSwitch((byte) value(values, 2176));
        hf.setFrequency((short) value(values, 2142));
        hf.setSetTemp(wholeTemperature(values,
                value(values, WaterUnitRegisterMap.CONTROL_MODE_ADDRESS) == 1 ? 1001 : 1002));
        hf.setOutTemp(wholeTemperature(values, 2123));
        hf.setOutHotTemp(wholeTemperature(values, 2124));
        hf.setInAuxTemp(wholeTemperature(values, 2130));
        // Main-control air temperatures retain their own source and are not overwritten here.
        hf.setTermTemp((short) 0);
        hx.setSuctionTemp(wholeTemperature(values, 2133));
        hx.setDefrostSignal(value(values, WaterUnitRegisterMap.STATUS_SYSTEM_INFO_ADDRESS) & 1);
        hx.setFanSpeed(value(values, 2191));
        hx.setElectricExpansion(value(values, 2187));
        hx.setSystemSwitch((byte) value(values, WaterUnitRegisterMap.CONTROL_POWER_ADDRESS));
    }

    private static int value(Map<Integer, Integer> values, int address) {
        return WaterUnitCloudMapper.value(values, address);
    }

    private static short wholeTemperature(Map<Integer, Integer> values, int address) {
        // HS retains tenths; the existing HF/HX fields store whole degrees.
        return (short) ((short) value(values, address) / 10);
    }
}
