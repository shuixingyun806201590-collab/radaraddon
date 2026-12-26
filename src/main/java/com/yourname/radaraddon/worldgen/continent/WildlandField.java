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

    static int sample(long seed, int x, int z, boolean forest) {
        long k = mix(seed ^ 0x0ad623cc632590a1L, x, z);
        double broad = patch(seed ^ 0xb12ea3b4L, x, z, 19);
        double fine = patch(~seed ^ 0x481f1a0dL, x, z, 6);
        double shade = .68*broad + .32*fine + ((k & 255)-127.5)*.00055;
        int soil = 0;
        if (forest && shade > .49) {
            soil = fine < .36 ? COARSE : fine < .54 ? ROOTED : fine < .70 ? PODZOL : MOSS;
        } else if (!forest && shade > .74) {
            soil = fine > .70 ? MOSS : fine > .50 ? ROOTED : COARSE;
        }
        double herb = .66*fine + .34*(1-broad);
        int plant = 0;
        if ((k >>> 8 & 255) < Math.max(0, herb-.28) * (forest ? 141 : 182)) {
            int pick = (int)(k >>> 16 & 127);
            if (forest) {
                if (soil == PODZOL && pick < 29) plant = MUSHROOM;
                else if (pick < 2) plant = BERRY;
                else if (pick < 22) plant = CARPET;
                else if (pick < 41) plant = LARGE;
                else plant = herb < .43 ? GRASS : FERN;
            } else if (herb > .58 && pick < 46) {
                // One dominant species per colony. No coordinate-grid cuts through the palette.
                double flower = patch(seed ^ 0x455ac887L, x, z, 26);
                plant = flower < .27 ? POPPY : flower < .445 ? DAISY : flower < .58 ? BLUE
                        : flower < .74 ? BLUET : DANDELION;
            } else if (broad < .29) plant = pick < 15 ? LARGE : FERN;
            else plant = pick < 22 ? TALL : GRASS;
        }
        int detail = 0;
        if ((k >>> 24 & 4095) < (forest ? 5 : 3)) {
            int kind = (int)(k >>> 40 & 7);
            detail = forest && kind < 2 ? STUMP : kind < 3 ? ROCK : kind < 5 ? FALLEN : SHRUB;
        }
        return soil | plant << 4 | detail << 8 | (int)(k >>> 48) << 12;
    }
}
