package com.yourname.radaraddon.campaign.city;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;

/** Compare with the same templates on the baseline classpath. */
public final class CityCacheChecks {
    public static void main(String[] args) {
        long hash = 1;
        int count = 0, cells = 0;
        for (var template : CityTemplates.all()) {
            CityLights.Patch patch = CityLights.patch(template);
            count++;
            hash = hash * 31 + template.index;
            for (int i = 0; i < patch.at.size(); i++) {
                hash = hash * 31 + Arrays.hashCode(patch.at.get(i));
                hash = hash * 31 + patch.states.get(i).hashCode();
                cells++;
            }
        }
        System.out.printf("templates=%d lamps/repairs=%d hash=%016x%n",count,cells,hash);
        var ref = new HashSet<Long>();
        var index = new CityCellSet();
        var random = new Random(25);
        for (int i = 0; i < 40000; i++) {
            long key = random.nextInt(4000)-2000;
            if (i % 197 == 0) { assert ref.remove(key)==index.remove(key); }
            else { assert ref.add(key)==index.add(key); }
            for (int j = 0; j < 8; j++) {
                long probe = random.nextInt(6000)-3000;
                assert index.contains(probe) == ref.contains(probe);
            }
            if (i%2000 == 0) assert Arrays.equals(index.toArray(),ref.toArray());
            if (i==20000) { ref.clear(); index.clear(); }
        }
        assert index.equals(ref);
        System.out.println("PASS incremental membership and seeded order");
    }
}
