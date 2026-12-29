package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 挂架换块（火箭巢计数等）后仍记住视觉平移。独立顶层类。 */
public final class RackVisualShiftStorage extends SavedData {

	public static final String KEY = "radaraddon_rack_visual_shift";

	private final Map<Long, Map<Long, Integer>> chunks = new ConcurrentHashMap<>();

	// A required accessor reads this exact field at login. Do not duplicate the saved shifts.
	@SuppressWarnings("unused")
	private final Map<Long, Integer> map = Collections.unmodifiableMap(new RackShiftView(chunks));

	public RackVisualShiftStorage() {}

	public static RackVisualShiftStorage get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(RackVisualShiftStorage::load, RackVisualShiftStorage::new, KEY);
	}

	public int get(BlockPos pos) {
		if (pos == null) {
			return 0;
		}
		var map = chunks.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
		return map == null ? 0 : map.getOrDefault(pos.asLong(), 0);
	}

	public void forChunk(ChunkPos chunk, BiConsumer<BlockPos, Integer> consumer) {
		var map = chunks.get(chunk.toLong());
		if (map != null) map.forEach((pos, value) -> consumer.accept(BlockPos.of(pos), value));
	}

	public void put(BlockPos pos, int packed) {
		if (pos == null) {
			return;
		}
		long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
		if (packed == 0) {
			var map = chunks.get(key);
			if (map == null || map.remove(pos.asLong()) == null) return;
			if (map.isEmpty()) chunks.remove(key);
		} else {
			chunks.computeIfAbsent(key, id -> new ConcurrentHashMap<>()).put(pos.asLong(), packed);
		}
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (var map : chunks.values()) for (Map.Entry<Long, Integer> e : map.entrySet()) {
			if (e.getValue() == null || e.getValue() == 0) {
				continue;
			}
			CompoundTag row = new CompoundTag();
			row.putLong("P", e.getKey());
			row.putInt("V", e.getValue());
			list.add(row);
		}
		tag.put("S", list);
		return tag;
	}

	public static RackVisualShiftStorage load(CompoundTag tag) {
		RackVisualShiftStorage s = new RackVisualShiftStorage();
		ListTag list = tag.getList("S", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			int v = row.getInt("V");
			if (v != 0) {
				s.put(BlockPos.of(row.getLong("P")), v);
			}
		}
		s.setDirty(false);
		return s;
	}
}

/** Live flat view for legacy login sync. Per-chunk storage remains authoritative. */
final class RackShiftView extends AbstractMap<Long, Integer> {
    private final Map<Long, Map<Long, Integer>> chunks;

    RackShiftView(Map<Long, Map<Long, Integer>> chunks) { this.chunks = chunks; }

    @Override public Integer get(Object key) {
        if (!(key instanceof Long packed)) return null;
        var bucket = chunks.get(ChunkPos.asLong(BlockPos.getX(packed) >> 4, BlockPos.getZ(packed) >> 4));
        return bucket == null ? null : bucket.get(packed);
    }

    @Override public Set<Entry<Long, Integer>> entrySet() {
        return new AbstractSet<>() {
            @Override public int size() {
                return chunks.values().stream().mapToInt(Map::size).sum();
            }
            @Override public Iterator<Entry<Long, Integer>> iterator() {
                return chunks.values().stream().flatMap(bucket -> bucket.entrySet().stream()).iterator();
            }
        };
    }
}
