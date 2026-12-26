package com.yourname.radaraddon.worldgen.continent;

import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.mix;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.patch;

/** Dry V8 microhabitats. One packed decision per eligible column, also usable by root dressing.
 * The two continuous fields make the edges of herb colonies differ from those of the soil. */
final class WildlandField {
    static final int MOSS = 1, COARSE = 2, ROOTED = 3, PODZOL = 4;
    static final int GRASS = 1, TALL = 2, FERN = 3, LARGE = 4, CARPET = 5, MUSHROOM = 6,
            BERRY = 7, DAISY = 8, BLUE = 9, BLUET = 10, POPPY = 11, DANDELION = 12;
    static final int ROCK = 1, FALLEN = 2, SHRUB = 3, STUMP = 4;

    private WildlandField() {}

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
