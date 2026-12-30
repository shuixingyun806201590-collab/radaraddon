package com.yourname.radaraddon.client;

/** Pure audio gain checks without loading a level or opening a sound device. */
public final class RotorSoundMixTest {
    private static void close(double expected, double actual) {
        if (!(Math.abs(expected - actual) < 1e-6)) throw new AssertionError(actual + " != " + expected);
    }

    public static void main(String[] args) {
        close(.30, HeliRotorLoopSound.Layer.ROTOR.gain);
        close(.20, HeliRotorLoopSound.Layer.NEAR.gain);
        close(.26, HeliRotorLoopSound.Layer.FAR.gain);
        close(.26, RotorSoundMix.ENGINE_LOOP);
        close(0,RotorSoundMix.bed(0,1,true));
        close(1,RotorSoundMix.bed(1,1,true));
        for (int t=1;t<=200;t++) {
            for (boolean on:new boolean[]{false,true}) {
                float a=RotorSoundMix.bed((t-1)/200f,1,on), b=RotorSoundMix.bed(t/200f,1,on);
                if (a>=b || b>1 || b<=RotorSoundMix.bed(t/200f,0,on))throw new AssertionError(t);
            }
        }
        var mix = new RotorSoundMix();
        for (int n : new int[]{1, 2, 4, 9, 16, 64}) {
            mix.reset(19, 1);
            for (int i = 0; i < n; i++) {
                mix.addRotor(19);
                mix.addRotor(0);
                mix.addRotor(23);
            }
            mix.addRotor(37);
            close(.65 / Math.sqrt(n), mix.gain(19));
            close(1 / Math.sqrt(n), mix.gain(23));
            close(1, mix.gain(37));
            close(1, mix.gain(0));
            close(1, n * Math.pow(mix.gain(23), 2));
        }
        mix.reset(0, .5f);
        mix.addRotor(19);
        close(.5, mix.gain(19));
        close(.5, mix.gain(0));
        mix.reset(19, 0);
        close(0, mix.gain(19));
        close(0, mix.gain(23));
        System.out.println("RotorSoundMixTest PASS 0.30/0.20/0.26, 1/2/4/9/16/64 sources, passenger 0.65, independent ships, static, reset, mute");
    }
}
