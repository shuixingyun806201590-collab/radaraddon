package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.RegisterEvent;

import java.util.IdentityHashMap;
import java.util.Map;

/** Only these natural surface materials are allowed to acquire a fractional height. */
public final class TerracePalette {
    private static final Map<Block, TerraceBlock> BY_BASE = new IdentityHashMap<>(32);

    private TerracePalette() {}

    static void register(RegisterEvent.RegisterHelper<Block> registry) {
        add(registry, "grass_block", Blocks.GRASS_BLOCK);
        add(registry, "dirt", Blocks.DIRT);
        add(registry, "coarse_dirt", Blocks.COARSE_DIRT);
        add(registry, "rooted_dirt", Blocks.ROOTED_DIRT);
        add(registry, "podzol", Blocks.PODZOL);
        add(registry, "mycelium", Blocks.MYCELIUM);
        add(registry, "moss_block", Blocks.MOSS_BLOCK);
        add(registry, "sand", Blocks.SAND);
        add(registry, "red_sand", Blocks.RED_SAND);
        add(registry, "gravel", Blocks.GRAVEL);
        add(registry, "mud", Blocks.MUD);
        add(registry, "clay", Blocks.CLAY);
        add(registry, "stone", Blocks.STONE);
        add(registry, "andesite", Blocks.ANDESITE);
        add(registry, "granite", Blocks.GRANITE);
        add(registry, "diorite", Blocks.DIORITE);
        add(registry, "tuff", Blocks.TUFF);
        add(registry, "calcite", Blocks.CALCITE);
        add(registry, "deepslate", Blocks.DEEPSLATE);
        add(registry, "sandstone", Blocks.SANDSTONE);
        add(registry, "red_sandstone", Blocks.RED_SANDSTONE);
        add(registry, "terracotta", Blocks.TERRACOTTA);
        add(registry, "snow_block", Blocks.SNOW_BLOCK);
    }

    private static void add(RegisterEvent.RegisterHelper<Block> registry, String id, Block base) {
        TerraceBlock block = new TerraceBlock(base);
        registry.register(new ResourceLocation(RadarAddonMod.MOD_ID, "terrace_" + id), block);
        BY_BASE.put(base, block);
    }

    public static TerraceBlock forMaterial(Block base) { return BY_BASE.get(base); }
}
