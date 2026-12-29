package com.yourname.radaraddon.destruction;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dimension-local world data. Positions, wall-clock milliseconds and a named palette survive restarts
 * and registry reorderings. The outstanding rows remain authoritative throughout an async sort. */
final class TerrainRestoreData extends SavedData {
    private static final int FORMAT = 1;
    private static final String KEY = "radaraddon_wilderness_repair";
    final TerrainRestoreQueue queue = new TerrainRestoreQueue();
    final Map<UUID, BlockPos> beds = new HashMap<>();
    final Long2ByteOpenHashMap columns = new Long2ByteOpenHashMap();
    long columnTick = Long.MIN_VALUE;
    long warnAfter;
    private CompoundTag unknown;

    static TerrainRestoreData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TerrainRestoreData::load, TerrainRestoreData::new, KEY);
    }

    boolean locked() { return unknown != null; }

    static long chunk(BlockPos pos) { return ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4); }

    void cancel(BlockPos pos) {
        if (queue.cancel(chunk(pos), pos.asLong())) setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag) {
        if (locked()) return unknown.copy();
        tag.putInt("Version", FORMAT);
        var offline = new ListTag();
        beds.forEach((id, pos) -> {
            var row = new CompoundTag();
            row.putUUID("Owner", id);
            row.putLong("Bed", pos.asLong());
            offline.add(row);
        });
        tag.put("Bases", offline);
        var indices = new Int2IntOpenHashMap();
        var palette = new ListTag();
        long[] positions = new long[queue.size()], times = new long[queue.size()];
        int[] states = new int[queue.size()];
        int i = 0;
        for (var batch : queue.batches()) for (var cell : batch.rows.values()) {
            int slot = indices.getOrDefault(cell.state(), -1);
            if (slot < 0) {
                slot = palette.size();
                palette.add(NbtUtils.writeBlockState(Block.stateById(cell.state())));
                indices.put(cell.state(), slot);
            }
            positions[i] = cell.position();
            times[i] = cell.brokenAt();
            states[i++] = slot;
        }
        tag.put("Palette", palette);
        tag.putLongArray("Positions", positions);
        tag.putLongArray("Times", times);
        tag.putIntArray("States", states);
        return tag;
    }

    static TerrainRestoreData load(CompoundTag tag) {
        var data = new TerrainRestoreData();
        long[] positions = tag.getLongArray("Positions"), times = tag.getLongArray("Times");
        int[] states = tag.getIntArray("States");
        var palette = tag.getList("Palette", Tag.TAG_COMPOUND);
        if (tag.getInt("Version") != FORMAT || positions.length > TerrainRestoreQueue.MAX_CELLS ||
                times.length != positions.length || states.length != positions.length || palette.size() > 4096) {
            data.unknown = tag;
            return data;
        }
        for (Tag entry : tag.getList("Bases", Tag.TAG_COMPOUND)) {
            var base = (CompoundTag)entry;
            if (base.hasUUID("Owner") && base.contains("Bed", Tag.TAG_LONG))
                data.beds.put(base.getUUID("Owner"), BlockPos.of(base.getLong("Bed")));
        }
        int[] ids = new int[palette.size()], phases = new int[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i));
            ids[i] = Block.getId(state);
            phases[i] = TerrainRestoreRules.phase(state);
        }
        for (int i = 0; i < positions.length; i++) {
            int slot = states[i];
            if (slot < 0 || slot >= ids.length || phases[slot] == TerrainRestoreRules.IGNORE) continue;
            var pos = BlockPos.of(positions[i]);
            data.queue.record(chunk(pos), positions[i], pos.getY(), ids[slot], phases[slot], times[i]);
        }
        return data;
    }
}
