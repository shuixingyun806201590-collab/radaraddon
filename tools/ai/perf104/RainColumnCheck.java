package com.yourname.radaraddon.weather;

import java.util.Random;

/** Compares the real weather field at the feet and head of simulated entities. */
public final class RainColumnCheck {
    public static void main(String[] args) {
        var reference = new WeatherSample();
        var cached = new RainColumn();
        var rng = new Random(104);
        int hits = 0;
        for (int i=0;i<50000;i++) {
            int x = rng.nextInt(60000001)-30000000;
            int z = rng.nextInt(60000001)-30000000;
            long tick = rng.nextLong();
            for (int j=0;j<6;j++) {
                if (j==1) { cached.value.rain=-1; hits++; }
                if (j==2) x++;
                if (j==3) z--;
                if (j==4) tick++;
                if (j==5) { cached.value.rain=-1; cached.valid=false; }
                RegionalWeatherField.sample(tick,0,x,z,reference);
                var actual = cached.base(tick,x,z);
                if (j==1) {
                    assert actual.rain==-1;
                    actual.rain=reference.rain;
                }
                assert actual.rain==reference.rain && actual.storm==reference.storm
                    && actual.cloudBase==reference.cloudBase && actual.humidity==reference.humidity
                    && actual.coverage==reference.coverage && actual.lowMist==reference.lowMist
                    && actual.variation==reference.variation;
            }
        }
        System.out.println("PASS 300000 field comparisons, same column hits="+hits+" and explicit invalidation");
    }
}
