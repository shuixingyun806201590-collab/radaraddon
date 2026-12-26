package com.yourname.radaraddon.client.director;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

record DirectorPcm(float[] samples, int rate) {
    static final int RATE = 48000;

    boolean blend(float[] mix, int start, double step, float gain) {
        boolean used = false;
        for (int i = Math.max(0, start); i < mix.length; i++) {
            double sample = (i - start) * step;
            if (sample >= samples.length) break;
            int k = (int) sample;
            float a = samples[k], b = samples[Math.min(k + 1, samples.length - 1)];
            mix[i] += (a + (b - a) * (float) (sample - k)) * gain;
            used = true;
        }
        return used;
    }

    static byte[] wave(float[] mix) {
        int size = mix.length * 2;
        ByteBuffer out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(0x46464952).putInt(36 + size).putInt(0x45564157).putInt(0x20746d66).putInt(16);
        out.putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2);
        out.putShort((short) 2).putShort((short) 16).putInt(0x61746164).putInt(size);
        for (float v : mix) out.putShort((short) Math.round(32767 * Math.tanh(v)));
        return out.array();
    }
}
