package com.hy.greenbuilding.mqtt;

import org.junit.Test;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class WaterUnitCloudMapperTest {
    private Map<Integer, Integer> status() {
        Map<Integer, Integer> values = new HashMap<>();
        values.put(911, 1);
        values.put(912, 1);
        values.put(2114, 4);
        values.put(2123, 170);
        return values;
    }

    private int word(byte[] data, int index) {
        return ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN).getShort(index * 2) & 0xFFFF;
    }

    @Test
    public void hsKeepsLegacyLengthBigEndianAndSignedTenths() {
        Map<Integer, Integer> values = status();
        values.put(1001, 220);
        values.put(2133, (-28) & 0xFFFF);
        values.put(2137, (-53) & 0xFFFF);
        values.put(2138, 392);
        values.put(2135, 57);
        values.put(2136, 228);
        values.put(2141, 55);
        values.put(2142, 54);
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        assertEquals(114, hs.length);
        assertEquals(220, word(hs, 4));
        assertEquals(170, word(hs, 9));
        assertEquals(-28, (short) word(hs, 11));
        assertEquals(0xFF, hs[26] & 0xFF);
        assertEquals(0xCB, hs[27] & 0xFF);
        assertEquals(392, word(hs, 14));
        assertEquals(57, word(hs, 15));
        assertEquals(228, word(hs, 16));
        assertEquals(55, word(hs, 17));
        assertEquals(54, word(hs, 18));
    }

    @Test
    public void screenshotTemperaturesRetainTheirTenthsIncludingNegativeValues() {
        Map<Integer, Integer> values = status();
        int[][] samples = {
                {1002, 3, 215}, {1001, 4, 220}, {2123, 9, 170}, {2124, 10, 270},
                {2133, 11, -28}, {2130, 12, 815}, {2137, 13, -53},
                {2138, 14, 392}, {2144, 21, 265}
        };
        for (int[] sample : samples) {
            values.put(sample[0], sample[2] & 0xFFFF);
        }
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        for (int[] sample : samples) {
            BigDecimal decoded = BigDecimal.valueOf((short) word(hs, sample[1]), 1);
            assertEquals("Temperature HS word " + sample[1],
                    BigDecimal.valueOf(sample[2], 1), decoded);
        }
    }

    @Test
    public void fractionalMpaRequiresReceiverScaleRatherThanIntegerDivisionBeforePacking() {
        Map<Integer, Integer> values = status();
        for (int raw : new int[]{1, 57, 99, 100, 228, 650}) {
            values.put(2135, raw);
            values.put(2136, raw);
            byte[] hs = WaterUnitCloudMapper.buildHs(values);
            // A 0.1-bar register is 0.01 MPa. Preserve this precision on the wire.
            BigDecimal expectedMpa = BigDecimal.valueOf(raw, 2);
            assertEquals(expectedMpa, BigDecimal.valueOf(word(hs, 15), 2));
            assertEquals(expectedMpa, BigDecimal.valueOf(word(hs, 16), 2));
            if (raw % 100 != 0) {
                assertTrue(expectedMpa.compareTo(BigDecimal.valueOf(raw / 100)) != 0);
            }
        }
    }

    @Test
    public void systemOneUsesCorrectFanValveAndSettingsSources() {
        Map<Integer, Integer> values = status();
        values.put(2187, 115);
        values.put(2188, 480);
        values.put(2189, 999);
        values.put(2190, 998);
        values.put(2191, 298);
        values.put(2192, 997);
        values.put(2193, 300);
        values.put(2147, 220);
        values.put(2148, 136);
        values.put(2149, 17);
        values.put(2113, 37);
        values.put(1120, 11);
        values.put(1121, 47111);
        values.put(1128, 51);
        values.put(1050, 2);
        values.put(1086, 470);
        values.put(1090, 3);
        values.put(1092, 200);
        values.put(1093, 70);
        values.put(1430, 1);
        values.put(1431, 850);
        values.put(1432, 100);
        values.put(1434, 500);
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        assertEquals(300, word(hs, 24));
        assertEquals(220, word(hs, 25));
        assertEquals(136, word(hs, 26));
        assertEquals(17, word(hs, 27));
        assertEquals(298, word(hs, 28));
        assertEquals(37, word(hs, 29));
        assertEquals(115, word(hs, 42));
        assertEquals(480, word(hs, 43));
        int[] expectedSettings = {51, 2, 470, 3, 200, 70, 1, 850, 100, 500, 11, 47111};
        for (int i = 0; i < expectedSettings.length; i++) {
            assertEquals("HS settings word " + (45 + i), expectedSettings[i], word(hs, 45 + i));
        }
    }

    @Test
    public void enthalpyValveTracksSystemOneAuxiliaryEevAsBinaryState() {
        Map<Integer, Integer> values = status();
        values.put(2190, 480); // System 2 must not control the system 1 enthalpy valve.
        values.put(2180, 1); // The spray solenoid is a separate output.
        assertEquals(0, word(WaterUnitCloudMapper.buildHs(values), 41));
        for (int opening : new int[]{0, 1, 2, 480, 0}) {
            values.put(2188, opening);
            byte[] hs = WaterUnitCloudMapper.buildHs(values);
            assertEquals("Enthalpy state at auxiliary EEV opening " + opening,
                    opening > 0 ? 1 : 0, word(hs, 41));
            assertEquals(opening, word(hs, 43));
        }
    }

    @Test
    public void faultSixIsReconstructedRatherThanCopyingWaterFaultSix() {
        Map<Integer, Integer> values = status();
        values.put(2115, 0x8001);
        values.put(2116, 0x8020);
        values.put(2117, 0x0040);
        values.put(2119, 0xFF00);
        values.put(2120, 0xFFFF);
        values.put(2109, 0xFFFF); // Water F06 is not legacy fault 6.
        values.put(2100, 0xFF81); // Only low 8 bits match legacy fault 6.
        values.put(2114, 0x8904); // Return-water sensor + fan 1 + fan 2 repeated fault.
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        assertEquals(0x8001, word(hs, 31));
        assertEquals(0x8020, word(hs, 32));
        assertEquals(0x0040, word(hs, 33));
        assertEquals(0xFF00, word(hs, 34));
        assertEquals(0xFE7F, word(hs, 35));
        assertEquals(0x4581, word(hs, 36));
    }

    @Test
    public void systemBitmapMapsRuntimeLockWithoutInventingSterilisationStatus() {
        Map<Integer, Integer> values = status();
        values.put(2114, 0xFFE5);
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        assertEquals(0xE5, word(hs, 30));
        assertEquals(1, word(hs, 1));
        values.put(2114, 0x0024); // Sterilisation is absent in the legacy system bitmap.
        assertEquals(4, word(WaterUnitCloudMapper.buildHs(values), 30));
    }

    @Test
    public void modeCodesTranslateWaterCoolingZeroAndHeatingOne() {
        Map<Integer, Integer> values = status();
        assertEquals(2, WaterUnitCloudMapper.legacyMode(values));
        values.put(912, 0);
        assertEquals(1, WaterUnitCloudMapper.legacyMode(values));
        values.put(2114, 8);
        assertEquals(5, WaterUnitCloudMapper.legacyMode(values));
        values.put(911, 0);
        assertEquals(0, WaterUnitCloudMapper.legacyMode(values));
        values.put(911, 1);
        values.put(2114, 2);
        assertEquals(0, WaterUnitCloudMapper.legacyMode(values));
        values.put(2114, 4);
        values.put(912, 99);
        assertEquals(5, WaterUnitCloudMapper.legacyMode(values));
    }

    @Test
    public void incompleteSnapshotIsNotPublished() {
        assertNull(WaterUnitCloudMapper.buildHs(new HashMap<>()));
        for (int address : new int[]{911, 912, 2114, 2123}) {
            Map<Integer, Integer> values = status();
            values.remove(address);
            assertNull(WaterUnitCloudMapper.buildHs(values));
        }
    }

    @Test
    public void waterMapperLeavesMasterSlotsUntouchedAndIgnoresReservedRegisters() {
        Map<Integer, Integer> values = status();
        values.put(2121, 210);
        values.put(2122, 350);
        values.put(2125, 456);
        values.put(2146, 123);
        values.put(2186, 345);
        byte[] hs = WaterUnitCloudMapper.buildHs(values);
        for (int index : new int[]{5, 6, 7, 8, 23, 40, 44}) {
            assertEquals("Unassigned water mapper HS word " + index, 0, word(hs, index));
        }
    }

    @Test
    public void sharedTopicsUseWholeSignedDegreesAndKeepSmallBoardParameters() {
        Map<Integer, Integer> values = status();
        values.put(1001, 225);
        values.put(2133, (-28) & 0xFFFF);
        values.put(2130, (-53) & 0xFFFF);
        values.put(2142, 55);
        values.put(2191, 298);
        values.put(2187, 115);
        HFTopic hf = new HFTopic();
        HXTopic hx = new HXTopic();
        hx.setControlBoardType((byte) 7);
        byte boardType = hx.getControlBoardType();
        WaterUnitCloudBridge.updateTopics(values, hf, hx);
        assertEquals(22, hf.getSetTemp());
        assertEquals(17, hf.getOutTemp());
        assertEquals(-5, hf.getInAuxTemp());
        assertEquals(55, hf.getFrequency());
        assertEquals(-2, hx.getSuctionTemp());
        assertEquals(298, hx.getFanSpeed());
        assertEquals(115, hx.getElectricExpansion());
        assertEquals(3, hx.getOutTermChoice());
        assertEquals(boardType, hx.getControlBoardType());
        assertEquals(1, hx.getSystemSwitch());
        WaterUnitCloudBridge.updateTopics(new HashMap<>(), hf, hx);
        assertEquals(0, hx.getFanSpeed());
        assertEquals(0, hx.getSuctionTemp());
        assertEquals(boardType, hx.getControlBoardType());
    }
}
