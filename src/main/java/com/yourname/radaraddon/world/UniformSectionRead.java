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
        Block block = switch (entry.getString("Name")) {
            case "minecraft:air" -> Blocks.AIR;
            case "minecraft:stone" -> Blocks.STONE;
            case "minecraft:dirt" -> Blocks.DIRT;
            case "minecraft:bedrock" -> Blocks.BEDROCK;
            default -> null;
        };
        if (block == null || !block.getStateDefinition().getProperties().isEmpty()
                || !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString()
                        .equals(entry.getString("Name"))) return null;
        return new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, block.defaultBlockState(),
                PalettedContainer.Strategy.SECTION_STATES);
    }
}
