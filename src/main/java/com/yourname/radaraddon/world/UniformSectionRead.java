package com.yourname.radaraddon.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Equivalent to the vanilla empty-section constructor, with a fresh mutable palette per read. */
public final class UniformSectionRead {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableUniformRead");
    private UniformSectionRead() {}

    public static PalettedContainer<BlockState> decode(Object input) {
        if (OFF || !(input instanceof CompoundTag root) || root.size() != 1
                || !(root.get("palette") instanceof ListTag list) || list.size() != 1
                || !(list.get(0) instanceof CompoundTag entry) || entry.size() != 1) return null;
        String name = entry.getString("Name");
        Block block = switch (name) {
            case "minecraft:air" -> Blocks.AIR;
            case "minecraft:stone" -> Blocks.STONE;
            case "minecraft:dirt" -> Blocks.DIRT;
            case "minecraft:bedrock" -> Blocks.BEDROCK;
            case "minecraft:cave_air" -> Blocks.CAVE_AIR;
            case "minecraft:granite" -> Blocks.GRANITE;
            case "minecraft:diorite" -> Blocks.DIORITE;
            case "minecraft:andesite" -> Blocks.ANDESITE;
            case "minecraft:tuff" -> Blocks.TUFF;
            case "minecraft:netherrack" -> Blocks.NETHERRACK;
            case "minecraft:end_stone" -> Blocks.END_STONE;
            default -> null;
        };
        // Reject anything with properties or a remapped key. Do not stringify a ResourceLocation per section.
        if (block == null || !block.defaultBlockState().getValues().isEmpty()) return null;
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        if (key == null || !"minecraft".equals(key.getNamespace())
                || key.getPath().length() != name.length() - 10 || !name.endsWith(key.getPath())) return null;
        return new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, block.defaultBlockState(),
                PalettedContainer.Strategy.SECTION_STATES);
    }
}
