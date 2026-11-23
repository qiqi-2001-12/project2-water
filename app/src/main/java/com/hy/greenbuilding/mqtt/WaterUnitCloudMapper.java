package com.hy.greenbuilding.mqtt;

import com.hy.greenbuilding.modbus.WaterUnitRegisterMap;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

/** Converts water-unit registers to the existing 57-word, big-endian HS contract. */
public final class WaterUnitCloudMapper {
    public static final int OUTSIDE_TYPE = 3;
    public static final int HS_LENGTH = 114;

    // HS word index -> confirmed water-unit address. Never bind reserved B/Y registers.
    private static final int[][] BINDINGS = {
            {2, 1013}, {3, 1002}, {4, 1001},
            {9, 2123}, {10, 2124}, {11, 2133}, {12, 2130},
            {13, 2137}, {14, 2138}, {15, 2135}, {16, 2136},
            {17, 2141}, {18, 2142}, {19, 2139}, {20, 2143},
            {21, 2144}, {22, 2145}, {24, 2193}, {25, 2147},
            {26, 2148}, {27, 2149}, {28, 2191},
            {29, WaterUnitRegisterMap.STATUS_SOFTWARE_VERSION_ADDRESS},
            {31, WaterUnitRegisterMap.STATUS_FAULT_INFO_1_ADDRESS},
            {32, WaterUnitRegisterMap.STATUS_FAULT_INFO_2_ADDRESS},
            {33, WaterUnitRegisterMap.STATUS_FAULT_INFO_3_ADDRESS},
            {34, WaterUnitRegisterMap.STATUS_FAULT_INFO_4_ADDRESS},
            {35, WaterUnitRegisterMap.STATUS_FAULT_INFO_5_ADDRESS},
            {37, 2175}, {38, 2176}, {39, 2177}, {42, 2187}, {43, 2188},
            {45, 1128}, {46, 1050}, {47, 1086}, {48, 1090},
            {49, 1092}, {50, 1093}, {51, 1430}, {52, 1431},
            {53, 1432}, {54, 1434}, {55, 1120}, {56, 1121}
    };

    private WaterUnitCloudMapper() {
    }

    public static boolean hasStatus(Map<Integer, Integer> values) {
        return values.containsKey(WaterUnitRegisterMap.CONTROL_POWER_ADDRESS)
                && values.containsKey(WaterUnitRegisterMap.CONTROL_MODE_ADDRESS)
                && values.containsKey(WaterUnitRegisterMap.STATUS_SYSTEM_INFO_ADDRESS)
                && values.containsKey(2123);
    }

    /** Null means no usable water-unit snapshot; do not publish old legacy HS data instead. */
    public static byte[] buildHs(Map<Integer, Integer> values) {
        if (!hasStatus(values)) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.allocate(HS_LENGTH).order(ByteOrder.BIG_ENDIAN);
        for (int[] binding : BINDINGS) {
            put(buffer, binding[0], value(values, binding[1]));
        }
        // 增焓阀与系统1辅助EEV联动：开度大于0为开启，关闭为0；辅助EEV仍上报原开度。
        put(buffer, 41, value(values, 2188) > 0 ? 1 : 0);
        int system = value(values, WaterUnitRegisterMap.STATUS_SYSTEM_INFO_ADDRESS);
        put(buffer, 0, legacyMode(values));
        put(buffer, 1, system & 1);
        // Water bit 5 is sterilisation; legacy bit 5 is runtime lock (water bit 10).
        put(buffer, 30, (system & 0x00DF) | ((system & 0x0400) >> 5));
        // Legacy fault 6 combines water F08 low eight bits and A01 sensor/fan faults.
        int fault6 = value(values, WaterUnitRegisterMap.STATUS_FAULT_INFO_8_ADDRESS) & 0x00FF;
        fault6 |= system & 0x0300;
        fault6 |= (system & 0xF800) >> 1;
        put(buffer, 36, fault6);
        // Water F05 bits 7/8 have no names in the legacy decoder.
        put(buffer, 35, value(values, WaterUnitRegisterMap.STATUS_FAULT_INFO_5_ADDRESS) & ~0x0180);
        return buffer.array();
    }

    public static int legacyMode(Map<Integer, Integer> values) {
        int system = value(values, WaterUnitRegisterMap.STATUS_SYSTEM_INFO_ADDRESS);
        if (value(values, WaterUnitRegisterMap.CONTROL_POWER_ADDRESS) == 0
                || (system & 0x0002) != 0) {
            return 0;
        }
        if ((system & 0x0008) != 0) {
            return 5;
        }
        int mode = value(values, WaterUnitRegisterMap.CONTROL_MODE_ADDRESS);
        return mode == 0 ? 1 : mode == 1 ? 2 : 5;
    }

    private static void put(ByteBuffer buffer, int word, int value) {
        buffer.putShort(word * 2, (short) value);
    }

    static int value(Map<Integer, Integer> values, int address) {
        Integer value = values.get(address);
        return value == null ? 0 : value & 0xFFFF;
    }
}
