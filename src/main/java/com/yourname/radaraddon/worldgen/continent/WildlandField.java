package com.yourname.radaraddon.worldgen.continent;

import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.mix;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.patch;

/** Dry V8 microhabitats. One packed decision per eligible column, also usable by root dressing.
 * The two continuous fields make the edges of herb colonies differ from those of the soil. */
public final class WildlandField {
    static final int MOSS = 1, COARSE = 2, ROOTED = 3, PODZOL = 4;
    static final int GRASS = 1, TALL = 2, FERN = 3, LARGE = 4, CARPET = 5, MUSHROOM = 6,
            BERRY = 7, DAISY = 8, BLUET = 10, POPPY = 11;
    public static final int BLUE = 9, DANDELION = 12, HEATHER = 13;
    static final int ROCK = 1, FALLEN = 2, SHRUB = 3, STUMP = 4;

    private WildlandField() {}

    // V9. The 384 m hue field is independent of the 128 m glades. Large sweeps
    // of unbroken green separate banks of a single colour. Zero means plain.
    static double band(long seed, int x, int z) {
        return .8 * patch(seed ^ 0x866f3cd7L, x, z, 128)
                + .2 * patch(seed ^ 0xab173c68L, x, z, 38);
    }

    static double cover(long seed, int x, int z) {
        double field = band(seed, x, z);
        if (field <= .567) return 0;
        double clump = .67 * patch(seed ^ 0x388bca71L, x, z, 19)
                + .33 * patch(seed ^ 0x29f8ce53L, x, z, 6);
        return WonderSite.smooth(.567, .657, field) * WonderSite.smooth(.22, .49, clump);
    }

    private static int hue(long seed, int x, int z) {
        double flower = patch(seed ^ 0x455ac887L, x, z, 384);
        return flower < .408 ? BLUE : flower < .592 ? DANDELION : HEATHER;
    }

    /** Low-pass colour for distant terrain. No per-stem dithering at coarse LOD. */
    public static int flower(long seed, int x, int z) {
        return cover(seed, x, z) > .32 ? hue(seed, x, z) : 0;
    }

    // Bijective 6-bit permutation per 8x8 world stratum. A full core gets
    // exactly 24/64 flowers independent of seed, sign or chunk traversal order.
    static int rank(long seed, int x, int z) {
        long key = mix(~seed, x >> 3, z >> 3);
        int p = ((x & 7) | ((z & 7) << 3)) ^ (int)(key & 63);
        p = ((p ^ p >>> 3) * 45) & 63;
        p ^= (int)(key >>> 12 & 63);
        p = ((p ^ p >>> 2) * 53) & 63;
        return p ^ p >>> 3;
    }

    static int meadow(long seed, int x, int z, boolean wooded) {
        double forest = wooded ? density(seed, x, z) : 0;
        if (forest >= .60) return sample(seed, x, z, true);
        long k = mix(seed ^ 0x0ad623cc632590a1L, x, z);
        int plant = 0;
        if (rank(seed, x, z) < 24 * cover(seed, x, z)) plant = hue(seed, x, z);
        else if ((k & 255) < 38 + 85 * patch(~seed, x, z, 11))
            plant = (k >>> 8 & 31) < 3 ? TALL : GRASS;
        int detail = 0;
        if (forest >= .43 && forest < .51 && (k >>> 48 & 255) < 3) detail = SHRUB;
        else if ((k >>> 24 & 4095) < 3) {
            int kind = (int)(k >>> 40 & 7);
            detail = kind < 3 ? ROCK : kind < 5 ? FALLEN : SHRUB;
        }
        return plant << 4 | detail << 8 | (int)(k >>> 48) << 12;
    }

    // Shared with the tree placement mask. Deep forest is stricter than a forest biome:
    // a sunlit glade inside that biome still receives the uninterrupted meadow treatment.
    static double density(long seed, int x, int z) {
        long s = seed ^ 0x2721046a078e9b5bL;
        return .65 * patch(s, x, z, 33) + .35 * patch(~s, x, z, 11);
    }

    static int survey(long seed, int x, int z, boolean forestBiome) {
        double forest = forestBiome ? density(seed,x,z) : 0;
        int choice = sample(seed,x,z,forest >= .60);
        if (forest >= .43 && forest < .51 && (choice >>> 12 & 255) < 3)
            choice = (choice & ~0xf00) | SHRUB << 8;
        return choice;
    }

    // forest=true is reserved for mapped deep shade or the actual 2..4 block root apron.
    static int sample(long seed, int x, int z, boolean forest) {
        long k = mix(seed ^ 0x0ad623cc632590a1L, x, z);
        double broad = patch(seed ^ 0xb12ea3b4L, x, z, 19);
        double fine = patch(~seed ^ 0x481f1a0dL, x, z, 7);
        int soil = 0;
        // No per-block random term on the ground. The coarse/rooted zone is confined
        // to the interior of a shaded patch, even in the root pass.
        if (forest && .73*broad + .27*fine > .60) {
            soil = broad > .82 && fine < .46 ? (fine < .27 ? COARSE : ROOTED)
                    : fine < .58 ? PODZOL : MOSS;
        }
        double herb = .61*fine + .39*(forest ? broad : 1-broad);
        int plant = 0;
        // Continuous colony boundaries with gaps inside. Broad gaps receive no singletons.
        if (herb > .49 && (k >>> 8 & 255) < Math.min(191, (herb-.49)*690)) {
            int pick = (int)(k >>> 16 & 127);
            if (forest) {
                if (soil == PODZOL && pick < 29) plant = MUSHROOM;
                else if (pick < 2) plant = BERRY;
                else if (pick < 22) plant = CARPET;
                else if (pick < 41) plant = LARGE;
                else plant = FERN;
            } else if (herb > .64 && pick < 79) {
                double flower = patch(seed ^ 0x455ac887L, x, z, 26);
                plant = flower < .27 ? POPPY : flower < .445 ? DAISY : flower < .58 ? BLUE
                        : flower < .74 ? BLUET : DANDELION;
            } else if (broad < .29) plant = pick < 15 ? LARGE : FERN;
            else plant = pick < 38 ? TALL : GRASS;
        }
        int detail = 0;
        if ((k >>> 24 & 4095) < (forest ? 5 : 3)) {
            int kind = (int)(k >>> 40 & 7);
            detail = forest && kind < 2 ? STUMP : kind < 3 ? ROCK : kind < 5 ? FALLEN : SHRUB;
        }
        return soil | plant << 4 | detail << 8 | (int)(k >>> 48) << 12;
    }
}
