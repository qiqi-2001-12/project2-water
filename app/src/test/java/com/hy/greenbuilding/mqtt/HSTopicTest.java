package com.hy.greenbuilding.mqtt;

import com.hy.greenbuilding.protocol.ResPonseInfo.MainControlInfo;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class HSTopicTest {
    private byte[] mainControlStatus() {
        byte[] data = new byte[45];
        ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
        buffer.putShort(31, (short) 999); // NTC1 is not one of the four air temperatures.
        buffer.putShort(33, (short) 888); // NTC2 is not one of the four air temperatures.
        buffer.putShort(35, (short) 225); // NTC3: indoor, 22.5 C.
        buffer.putShort(37, (short) -53); // NTC4: supply air, -5.3 C.
        buffer.putShort(39, (short) 201); // NTC5: dehumidifying coil, 20.1 C.
        buffer.putShort(41, (short) 267); // NTC6: heating coil, 26.7 C.
        data[43] = 1;
        data[44] = 1;
        return data;
    }

    private Map<Integer, Integer> waterStatus() {
        Map<Integer, Integer> values = new HashMap<>();
        values.put(911, 1);
        values.put(912, 1);
        values.put(2114, 4);
        values.put(2123, 170);
        values.put(2121, 999);
        values.put(2122, 888);
        values.put(2135, 57);
        return values;
    }

    private short word(byte[] data, int index) {
        return ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN).getShort(index * 2);
    }

    @Test
    public void shorterMainControlStatusStillCarriesAllSixNtcValues() {
        HSTopic hs = new HSTopic();
        hs.updateMainControlTemperatures(Arrays.copyOf(mainControlStatus(), 43));
        byte[] merged = hs.withMainControlTemperatures(new byte[114]);
        assertEquals(225, word(merged, 5));
        assertEquals(-53, word(merged, 6));
        assertEquals(267, word(merged, 7));
        assertEquals(201, word(merged, 8));
    }

    @Test
    public void legacyHsKeepsMainControlChannelOrderAndEveryOtherByte() {
        HSTopic hs = new HSTopic();
        byte[] outdoor = new byte[114];
        Arrays.fill(outdoor, (byte) 0x6A);
        hs.setHsData(outdoor);
        hs.updateMainControlTemperatures(mainControlStatus());
        byte[] merged = hs.getHsData();
        assertEquals(225, word(merged, 5));
        assertEquals(-53, word(merged, 6));
        assertEquals(267, word(merged, 7));
        assertEquals(201, word(merged, 8));
        for (int i = 0; i < outdoor.length; i++) {
            if (i < 10 || i >= 18) {
                assertEquals("Unrelated HS byte " + i, outdoor[i], merged[i]);
            }
            assertEquals((byte) 0x6A, outdoor[i]);
        }
        // A later outdoor callback must not replace the main-control readings.
        hs.setHsData(new byte[114]);
        assertEquals(225, word(hs.getHsData(), 5));
    }

    @Test
    public void waterHsUsesMasterTemperaturesWithoutChangingWaterPressureOrOutdoorTemperature() {
        HSTopic hs = new HSTopic();
        hs.updateMainControlTemperatures(mainControlStatus());
        byte[] water = WaterUnitCloudMapper.buildHs(waterStatus());
        byte[] merged = hs.withMainControlTemperatures(water);
        assertEquals(114, merged.length);
        assertEquals(225, word(merged, 5));
        assertEquals(-53, word(merged, 6));
        assertEquals(267, word(merged, 7));
        assertEquals(201, word(merged, 8));
        assertEquals(170, word(merged, 9));
        assertEquals(57, word(merged, 15));
        assertEquals(0, word(water, 5));
        assertNull(hs.withMainControlTemperatures(null));
    }

    @Test
    public void waterBridgeLeavesAirTemperaturesIntactWithAndWithoutWaterFeedback() {
        HSTopic hs = new HSTopic();
        HFTopic hf = new HFTopic();
        HXTopic hx = new HXTopic();
        hs.updateMainControlTemperatures(mainControlStatus());
        hs.updateTemperatureTopics(hf, hx);
        hf.setInHotTemp((short) 19);
        for (Map<Integer, Integer> values : Arrays.asList(waterStatus(), new HashMap<Integer, Integer>())) {
            WaterUnitCloudBridge.updateTopics(values, hf, hx);
            assertEquals(22, hf.getInTemp());
            assertEquals(19, hf.getInHotTemp());
            assertEquals(22, word(hx.getInCircleTemp(), 0));
            assertEquals(-5, word(hx.getWindTemp(), 0));
            assertEquals(26, word(hx.getUpPipeTemp(), 0));
            assertEquals(20, word(hx.getHumidityPipeTemp(), 0));
        }
    }

    @Test
    public void absentOrShortMasterFeedbackDoesNotFabricateOrEraseTemperatures() {
        HSTopic hs = new HSTopic();
        HFTopic hf = new HFTopic();
        HXTopic hx = new HXTopic();
        hf.setInTemp((short) 31);
        byte[] legacy = new byte[114];
        ByteBuffer.wrap(legacy).putShort(10, (short) 310);
        hs.setHsData(legacy);
        hs.updateMainControlTemperatures(null);
        hs.updateMainControlTemperatures(new byte[42]);
        hs.updateTemperatureTopics(hf, hx);
        assertEquals(31, hf.getInTemp());
        assertEquals(310, word(hs.getHsData(), 5));
        byte[] feedback = mainControlStatus();
        hs.updateMainControlTemperatures(feedback);
        Arrays.fill(feedback, (byte) 0);
        hs.updateMainControlTemperatures(new byte[42]);
        assertEquals(225, word(hs.getHsData(), 5));
    }

    @Test
    public void receivingMainControlStatusCapturesTemperaturesBeforeUiSubscribers() {
        MqttUploadManager manager = MqttUploadManager.getInstance();
        HSTopic previous = manager.getmHsTopic();
        try {
            HSTopic topic = new HSTopic();
            manager.setmHsTopic(topic);
            new MainControlInfo(mainControlStatus());
            assertEquals(225, word(topic.getHsData(), 5));
            assertEquals(-53, word(topic.getHsData(), 6));
            assertEquals(267, word(topic.getHsData(), 7));
            assertEquals(201, word(topic.getHsData(), 8));
            new MainControlInfo(new byte[42]);
            assertEquals(225, word(topic.getHsData(), 5));
        } finally {
            manager.setmHsTopic(previous);
        }
    }
}
