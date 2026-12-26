package com.yourname.radaraddon.client.director;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Compile directly with DirectorPcm. All generated samples are short test signals. */
public final class AudioSelfTest {
    private static int passed;

    private static void check(boolean result, String label) {
        if (!result) throw new AssertionError(label);
        passed++;
    }

    private static void verifyWave(byte[] wave, float[] mix) {
        ByteBuffer data = ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN);
        check(wave.length == 44 + 2 * mix.length, "total bytes");
        check(data.getInt(0) == 0x46464952 && data.getInt(8) == 0x45564157, "RIFF WAVE");
        check(data.getInt(4) == wave.length - 8, "RIFF size");
        check(data.getInt(12) == 0x20746d66 && data.getInt(16) == 16, "fmt");
        check(data.getShort(20) == 1 && data.getShort(22) == 1, "PCM mono");
        check(data.getInt(24) == 48000 && data.getInt(28) == 96000, "sample and byte rates");
        check(data.getShort(32) == 2 && data.getShort(34) == 16, "block align and depth");
        check(data.getInt(36) == 0x61746164 && data.getInt(40) == mix.length * 2, "data chunk");
        for (int i = 0; i < mix.length; i++) {
            short pcm = data.getShort(44 + i*2);
            if (pcm != Math.round(32767 * Math.tanh(mix[i]))) throw new AssertionError("PCM " + i);
        }
        passed++;
    }

    public static void main(String[] args) throws IOException {
        DirectorPcm effect = new DirectorPcm(new float[]{0, 1, 0, -1}, 24000);
        double step = (double) effect.rate() / DirectorPcm.RATE;
        float[] track = new float[10];
        check(effect.blend(track, 1, step, .5f), "in-range effect");
        check(Arrays.equals(track, new float[]{0, 0, .25f, .5f, .25f, 0, -.25f, -.5f, -.5f, 0}),
                "half rate interpolation, gain and placement");
        check(effect.blend(track, 2, step * 2, .25f), "overlay");
        check(track[3] == .75f && track[5] == -.25f, "two effects sum, pitch doubles");
        float[] crop = new float[4];
        check(effect.blend(crop, -2, step, 1), "clip left");
        check(Arrays.equals(crop, new float[]{1, .5f, 0, -.5f}), "negative start retains source phase");
        check(effect.blend(crop, 2, 1, 1) && crop[3] == .5f, "clip right");
        float[] before = crop.clone();
        check(!effect.blend(crop, -8, step, 1) && !effect.blend(crop, 4, step, 1), "no overlap");
        check(Arrays.equals(crop, before), "non-intersecting event leaves track intact");
        verifyWave(DirectorPcm.wave(track), track);
        float[] overload = {999, -999, 0};
        byte[] wave = DirectorPcm.wave(overload);
        verifyWave(wave, overload);
        ByteBuffer bytes = ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN);
        check(bytes.getShort(44) == 32767 && bytes.getShort(46) == -32767, "hot mixes never wrap");
        float[] clip = new float[DirectorPcm.RATE / 2];
        effect.blend(clip, 120, step, .5f);
        effect.blend(clip, 122, step * 2, .25f);
        Files.write(Path.of(args[0]), DirectorPcm.wave(clip));
        System.out.println("DirectorPcm checks passed: " + passed);
    }
}
