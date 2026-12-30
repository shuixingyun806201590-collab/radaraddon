package com.yourname.radaraddon.audio;

import com.yourname.radaraddon.cannon.BlastProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class BlastPcmTest {
    public static void main(String[] args) throws Exception {
        Path root=Path.of("../../src/main/resources/assets");
        List<String> reads=new ArrayList<>();
        var catalog=new RadarSoundCatalog((ns,path)->{
            if (path.endsWith(".ogg")) reads.add(path);
            return Files.newInputStream(root.resolve(ns).resolve(path));
        },new Random(77));
        var fingerprint=new HashSet<Integer>();
        for (var fx:BlastProfile.values()) {
            reads.clear();
            int longest=0;
            for (int i=0;i<4;i++) {
                var clip=catalog.load(fx.event,false);
                if (clip.range()!=fx.reach || clip.pitch()!=1 || clip.samples().length<1000
                        || !fingerprint.add(Arrays.hashCode(clip.samples()))) throw new AssertionError(fx.event);
                longest=Math.max(longest,clip.samples().length);
            }
            if (reads.size()!=4 || fx==BlastProfile.COMPACT && longest>=44100*.8) throw new AssertionError(fx.event);
            System.out.printf(Locale.ROOT,"PCM %s reach=%dm max=%.3fs %s%n",fx.event,fx.reach,longest/44100.,reads);
        }
        var kinetic=catalog.load("cannon_mix.kinetic.127",false);
        if (kinetic.range()!=80 || !fingerprint.contains(Arrays.hashCode(kinetic.samples())))
            throw new AssertionError("incorrect kinetic crack");
        System.out.println("BlastPcmTest PASS 36 distinct decoded PCM samples, 9 disjoint banks, pitch=1");
    }
}
