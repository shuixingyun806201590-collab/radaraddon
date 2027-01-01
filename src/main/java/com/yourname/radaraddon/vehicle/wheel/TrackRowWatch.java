package com.yourname.radaraddon.vehicle.wheel;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * TR-4 → GV-5 hook: which ships have a track row that no longer drives (belt broken / thrown, or the sprocket shot away). The row
 * leader ({@link TrackBlockEntity#stepRow}) reports when its row changes between driving and not driving; the ground AI reads
 * {@link #disabled} each tick instead of inferring it from stuck events. Server thread only; the ground AI clears a ship when it lets the
 * hull go ({@link #forget}) and everything on server stop. An unloaded dimension drops only its own rows.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TrackRowWatch {
	/** ship id → (row leader BlockPos.asLong → dimension of the disabled row). */
	private static final Map<Long, Map<Long, ResourceKey<Level>>> ROWS = new HashMap<>();

	private TrackRowWatch() {
	}

	@SubscribeEvent
	public static void unload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) unload(level.dimension());
	}

	static void unload(ResourceKey<Level> dimension) {
		var ships = ROWS.values().iterator();
		while (ships.hasNext()) {
			var rows = ships.next();
			rows.values().removeIf(dimension::equals);
			if (rows.isEmpty()) ships.remove();
		}
	}

	/** Record a disabled row. A null dimension withdraws the old report. */
	static void report(long shipId, long rowKey, ResourceKey<Level> dimension) {
		if (shipId <= 0) return;
		var m = ROWS.get(shipId);
		if (m == null) {
			if (dimension == null) return;
			m = new HashMap<>();
			ROWS.put(shipId, m);
		}
		if (dimension != null) m.put(rowKey, dimension);
		else {
			m.remove(rowKey);
			if (m.isEmpty()) ROWS.remove(shipId);
		}
	}

	/** Rows of this ship that do not drive (0 = all drive or nothing known). */
	public static int disabled(long shipId) {
		var m = ROWS.get(shipId);
		return m == null ? 0 : m.size();
	}

	/** GV-11: the row leader keys ({@code BlockPos.asLong}, shipyard) of this ship's rows that do not drive; empty when none. */
	public static long[] rows(long shipId) {
		var m = ROWS.get(shipId);
		if (m == null || m.isEmpty()) return new long[0];
		long[] out = new long[m.size()];
		int i = 0;
		for (Long k : m.keySet()) out[i++] = k;
		return out;
	}

	public static void forget(long shipId) {
		ROWS.remove(shipId);
	}

	public static void clear() {
		ROWS.clear();
	}
}
