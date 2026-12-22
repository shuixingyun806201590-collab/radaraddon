package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;
import java.util.Random;

/** Mixed ownership, deletions, duplicates, negative cells, changes in group offsets. */
public final class CoverageClaimsCheck {
    public static void main(String[] args) throws Exception {
        var rng = new Random(81017);
        var atlas = new DhGroundDhCoverageAtlas();
        var field = atlas.getClass().getDeclaredField("previous");
        var len = atlas.getClass().getDeclaredField("previousCount");
        field.setAccessible(true);
        len.setAccessible(true);
        int[][] groups = new int[5][0];
        long[] last = null;
        for (int step = 0; step < 1600; step++) {
            int change = rng.nextInt(5);
            int[] g = groups[change] = new int[3 * rng.nextInt(256)];
            for (int i = 0; i < g.length; i += 3) {
                int w = 16 << rng.nextInt(3);
                g[i] = (rng.nextInt(12)-6)*w;
                g[i+1] = (rng.nextInt(12)-6)*w;
                g[i+2] = w;
            }
            int n = 0;
            for (var group : groups) n += group.length / 3;
            int[] raw = new int[3*n];
            long[] keys = new long[n];
            int at = 0;
            for (int j=0;j<5;j++) {
                System.arraycopy(groups[j],0,raw,at*3,groups[j].length);
                for (int k=0;k<groups[j].length;k+=3,at++) {
                    long x=(raw[at*3] >> 4)&0xfffffffL, z=(raw[at*3+1] >> 4)&0xfffffffL;
                    keys[at]=((j==4?7L:j)<<61)|(x<<33)|(z<<5)|Integer.numberOfTrailingZeros(raw[at*3+2]/16);
                }
            }
            long[] oracle = Arrays.stream(keys).sorted().distinct().toArray();
            if(step%41==0) {atlas.invalidate();last=null;}
            boolean changed = atlas.update(raw,n,8192,groups[0].length/3,groups[1].length/3,groups[2].length/3,groups[3].length/3);
            if (changed == Arrays.equals(oracle,last) || !Arrays.equals(oracle,0,oracle.length,
                    (long[])field.get(atlas),0,len.getInt(atlas))) throw new AssertionError(step);
            last=oracle;
        }
        System.out.println("1600 exact coverage comparisons passed");
    }
}
