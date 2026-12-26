package com.yourname.radaraddon.worldgen.continent;

import static com.yourname.radaraddon.worldgen.continent.WildlandField.*;

/** Exercise the shipped selector at both sides of zero and across chunk seams. No fake world. */
public final class WildlandChecks {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void inspect(boolean forest) {
        int soils = 0, herbs = 0, accents = 0, flips = 0, seams = 0, pairs = 0, same = 0, n = 0;
        int isolated = 0, adjacent = 0;
        int[] materials = new int[5], plants = new int[13], detail = new int[5];
        long start = System.nanoTime();
        for (long seed : new long[]{0, -13L, 0xff1c8d77L, 49012786L}) {
            for (int z=-256; z<256; z++) {
                int before = 0;
                for (int x=-256; x<256; x++) {
                    int r = sample(seed,x,z,forest);
                    int soil = r & 15, plant = r >>> 4 & 15, prop = r >>> 8 & 15;
                    if (soil > 0) {
                        soils++;
                        if (((before | sample(seed,x+1,z,true) | sample(seed,x,z-1,true)
                                | sample(seed,x,z+1,true)) & 15) == 0) isolated++;
                    }
                    if (x > -256 && plant != 0 && (before & 240) != 0) adjacent++;
                    if (plant > 0) herbs++;
                    if (prop > 0) accents++;
                    materials[soil]++;
                    plants[plant]++;
                    detail[prop]++;
                    check(plant != MUSHROOM || soil == PODZOL, "daylight mushroom substrate");
                    if (x > -256 && (forest ? (before & 15) != soil : ((before & 240) == 0) != (plant == 0))) {
                        flips++;
                        if ((x & 15) == 0) seams++;
                    }
                    if (x > -256 && plant >= DAISY && (before >>> 4 & 15) >= DAISY) {
                        pairs++;
                        if (plant == (before >>> 4 & 15)) same++;
                    }
                    before = r;
                    n++;
                }
            }
        }
        double micro = (System.nanoTime()-start)*.001*256/n;
        for (int i=0; i<4; i++) {
            int[] a = new int[256];
            for (int k=0; k<256; k++) a[k] = sample(17, (i-2)*16+(k&15), -16+(k>>4), forest);
            for (int k=255; k>=0; k--) check(a[k]==sample(17,(i-2)*16+(k&15),-16+(k>>4),forest),"order");
        }
        System.out.printf(java.util.Locale.ROOT, "PASS field forest=%b n=%d soil=%.2f%% herb=%.2f%% accents=%.2f/1k "
                        + "seam ratio=%.3f adjacent flowers=%d/%d, selector only %.2f us/256 samples%n",
                forest,n,100.*soils/n,100.*herbs/n,1000.*accents/n,16.*seams/flips,same,pairs,micro);
        check(forest ? soils>.15*n && soils<.38*n && isolated < soils/100 : soils == 0, "soil continuity");
        check(adjacent > .32*herbs, "No herb colonies");
        check(herbs>.06*n && herbs<.24*n && accents > n/3000 && accents < n/500, "sparse props");
        check(16.*seams/flips > .87 && 16.*seams/flips < 1.13, "chunk seam discontinuity");
        if (forest) for (int i=1; i<=PODZOL; i++) check(materials[i]>0, "soil absent");
        for (int i=1; i<=(forest ? STUMP : SHRUB); i++) check(detail[i]>0, "accent absent");
        if (forest) {
            for (int i=FERN; i<=BERRY; i++) check(plants[i]>0, "understory absent");
        } else {
            for (int i=DAISY; i<=DANDELION; i++) check(plants[i]>0, "flower absent");
            check(pairs>500 && same>.8*pairs, "isolated flowers");
        }
    }

    public static void main(String[] args) {
        inspect(false);
        inspect(true);
        int deep = 0, edge = 0;
        for (int z=-256; z<256; z++) for (int x=-256; x<256; x++) {
            int choice = survey(42,x,z,true);
            double d = density(42,x,z);
            if ((choice & 15) != 0) {
                check(d >= .60,"Exposed dirt in a forest glade");
                deep++;
            }
            if (d >= .43 && d < .51 && (choice >>> 8 & 15) == SHRUB) edge++;
        }
        check(deep > 2000 && deep < 35000 && edge > 100, "Forest shade or shrub edge missing");
    }
}
