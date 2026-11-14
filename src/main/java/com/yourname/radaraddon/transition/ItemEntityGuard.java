package com.yourname.radaraddon.transition;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;

/**
 * CVBG-RAIL-1 review M6: item entities that appear in a box while a transition runs are a bug (a block dropped
 * instead of moving); they are removed (no duplicate) and logged with a stack trace so the root cause is found. Same
 * idea as the shipyard's own guard, written here so ShipYardOps stays untouched. Server side; top-level class.
 */
public final class ItemEntityGuard {

	private final ServerLevel level;
	private final AABB box;
	private final Set<UUID> before = new HashSet<>();
	/** Drops the shipyard capture guard cancelled before this snapshot (gate-2 review: they never reach the world). */
	private final long cancelledBefore = com.yourname.radaraddon.shipyard.ShipYardCaptureGuard.cancelledDrops();

	private ItemEntityGuard(ServerLevel level, AABB box) {
		this.level = level;
		this.box = box;
	}

	public static ItemEntityGuard snapshot(ServerLevel level, AABB box) {
		ItemEntityGuard g = new ItemEntityGuard(level, box);
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
			g.before.add(e.getUUID());
		}
		return g;
	}

	/** Removes item entities that were not there at the snapshot; returns how many. */
	public int removeNew(String what) {
		int n = 0;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
			if (!before.contains(e.getUUID())) {
				e.discard();
				n++;
			}
		}
		long cancelled = com.yourname.radaraddon.shipyard.ShipYardCaptureGuard.cancelledDrops() - cancelledBefore;
		if (n > 0 || cancelled > 0) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.warn(
					"[CVBG] {}: {} item drops cancelled by the capture guard, {} item entities removed - a block dropped instead of moving (a bug)",
					what, cancelled, n, new IllegalStateException("dropped items during " + what));
		}
		return n + (int) Math.min(Integer.MAX_VALUE, cancelled);
	}
}
