package com.hy.greenbuilding.mqtt;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class HSTopic {
    private volatile byte[] hsData = new byte[114];
    // Big-endian tenths: indoor, supply air, heating coil, dehumidifying coil.
    private volatile byte[] mainControlTemperatures;

    public byte[] getHsData() {
        return withMainControlTemperatures(hsData);
    }

    public void setHsData(byte[] hsData) {
        this.hsData = hsData;
    }

    /** Same NTC routing as UpTempFragment: zero-based channels 2, 3, 5, 4. */
    public void updateMainControlTemperatures(byte[] status) {
        // 31-byte header, six two-byte NTC readings, two trailing control bytes.
        // 部分水系统主控固件返回43字节：前31字节头部后仍有完整NTC1~NTC6。
        if (status == null || status.length < 43) {
            return;
        }
        byte[] temperatures = new byte[8];
        System.arraycopy(status, 35, temperatures, 0, 2);
        System.arraycopy(status, 37, temperatures, 2, 2);
        System.arraycopy(status, 41, temperatures, 4, 2);
        System.arraycopy(status, 39, temperatures, 6, 2);
        mainControlTemperatures = temperatures;
    }

    /** Changes only HS words 5-8; water-unit and legacy outdoor data remain separate. */
    public byte[] withMainControlTemperatures(byte[] data) {
        byte[] temperatures = mainControlTemperatures;
        if (data == null || data.length < 18 || temperatures == null) {
            return data;
        }
        byte[] merged = data.clone();
        System.arraycopy(temperatures, 0, merged, 10, temperatures.length);
        return merged;
    }

    /** Existing HF/HX temperature fields use whole degrees; HS retains the source tenths. */
    public void updateTemperatureTopics(HFTopic hf, HXTopic hx) {
        byte[] temperatures = mainControlTemperatures;
        if (temperatures == null) {
            return;
        }
        ByteBuffer source = ByteBuffer.wrap(temperatures).order(ByteOrder.BIG_ENDIAN);
        short indoor = (short) (source.getShort(0) / 10);
        short supplyAir = (short) (source.getShort(2) / 10);
        short heatingCoil = (short) (source.getShort(4) / 10);
        short dehumidifyingCoil = (short) (source.getShort(6) / 10);
        hf.setInTemp(indoor);
        hx.setInCircleTemp(wholeDegrees(indoor));
        hx.setWindTemp(wholeDegrees(supplyAir));
        hx.setUpPipeTemp(wholeDegrees(heatingCoil));
        hx.setHumidityPipeTemp(wholeDegrees(dehumidifyingCoil));
    }

    private byte[] wholeDegrees(short value) {
        return ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort(value).array();
    }
}
