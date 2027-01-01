package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;

/** Bind the pure field to the vanilla palette after registry bootstrap. */
final class WildlandPattern {
    private WildlandPattern() {}

    // Vanilla's sunflower, lilac, rose and peony patches use RANDOM_PATCH,
    // lily of the valley uses NO_BONEMEAL_FLOWER. Ordinary grass still grows
    // clear of both alignments. Never consume the patch RNG to probe a variant.
    static boolean allowPatch(Object feature, FeaturePlaceContext<?> context, TerrainWorldSnapshot snapshot) {
        var guide = snapshot.guide();
        if (!guide.v9() || !(context.config() instanceof RandomPatchConfiguration patch)) return true;
        var origin = context.origin();
        int x = origin.getX(), z = origin.getZ();
        if (!ContinentGenerationSurface.protectedColumn(snapshot,x,z)) return true;
        if (feature == Feature.FLOWER || feature == Feature.NO_BONEMEAL_FLOWER) return false;
        int spread = patch.xzSpread();
        if (guide.trunks().reserved(x,z,Math.min(32,3 + (int)Math.ceil(spread * Math.sqrt(2))))) return false;
        var config = patch.feature().value().feature().value().config();
        if (config instanceof SimpleBlockConfiguration simple && simple.toPlace() instanceof SimpleStateProvider fixed) {
            var state = fixed.getState(context.random(),origin);
            return !state.is(BlockTags.FLOWERS) && !state.is(Blocks.SUNFLOWER) && !state.is(Blocks.ROSE_BUSH)
                    && !state.is(Blocks.PEONY) && !state.is(Blocks.LILAC);
        }
        return true;
    }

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
            case WildlandField.HEATHER -> Blocks.ALLIUM;
            default -> null;
        };
    }
}
