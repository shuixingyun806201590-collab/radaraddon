package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Bind the pure field to the vanilla palette after registry bootstrap. */
final class WildlandPattern {
    private WildlandPattern() {}

    static Block soil(int sample) {
        return switch (sample & 15) {
            case WildlandField.MOSS -> Blocks.MOSS_BLOCK;
            case WildlandField.PODZOL -> Blocks.PODZOL;
            case WildlandField.ROOTED -> Blocks.ROOTED_DIRT;
            case WildlandField.COARSE -> Blocks.COARSE_DIRT;
            default -> null;
        };
    }

    static Block plant(int sample) {
        return switch (sample >>> 4 & 15) {
            case WildlandField.GRASS -> Blocks.GRASS;
            case WildlandField.TALL -> Blocks.TALL_GRASS;
            case WildlandField.FERN -> Blocks.FERN;
            case WildlandField.LARGE -> Blocks.LARGE_FERN;
            case WildlandField.CARPET -> Blocks.MOSS_CARPET;
            case WildlandField.MUSHROOM -> (sample & 4096) != 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM;
            case WildlandField.BERRY -> Blocks.SWEET_BERRY_BUSH;
            case WildlandField.DAISY -> Blocks.OXEYE_DAISY;
            case WildlandField.BLUE -> Blocks.CORNFLOWER;
            case WildlandField.BLUET -> Blocks.AZURE_BLUET;
            case WildlandField.POPPY -> Blocks.POPPY;
            case WildlandField.DANDELION -> Blocks.DANDELION;
            default -> null;
        };
    }
}
