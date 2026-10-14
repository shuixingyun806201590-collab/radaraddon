package com.yourname.radaraddon.eo;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Read-only saved chunk palette. No Chunk, BE, generation or ticking is instantiated. */
final class OpticalChunkData {
    private final Map<Integer, OpticalSectionData> sections = new HashMap<>();
    final long tick;
    OpticalChunkData(CompoundTag nbt, long tick) {
        this.tick = tick;
        if (!"minecraft:full".equals(nbt.getString("Status")) && !"full".equals(nbt.getString("Status")))
            throw new IllegalArgumentException("Unfinished chunk");
        if (!nbt.contains("sections", 9)) throw new IllegalArgumentException("Unsupported or incomplete saved chunk");
        ListTag list = nbt.getList("sections", 10);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag section = list.getCompound(i);
            if (!section.contains("block_states", 10)) continue;
            CompoundTag states = section.getCompound("block_states");
            ListTag paletteTag = states.getList("palette", 10);
            if (paletteTag.isEmpty()) throw new IllegalArgumentException("Missing palette");
            BlockState[] palette = new BlockState[paletteTag.size()];
            for (int p = 0; p < palette.length; p++) {
                CompoundTag tag = paletteTag.getCompound(p);
                var key = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("Name"));
                if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) throw new IllegalArgumentException("Unknown block");
                palette[p] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
            }
            sections.put(section.getInt("Y"), new OpticalSectionData(palette, states.getLongArray("data")));
        }
    }
    BlockState get(BlockPos pos) {
        OpticalSectionData section = sections.get(pos.getY() >> 4);
        return section == null ? Blocks.AIR.defaultBlockState() : section.get(pos);
    }
}
