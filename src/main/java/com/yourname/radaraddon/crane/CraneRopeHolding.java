package com.yourname.radaraddon.crane;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client copy of who holds a crane sling rope, per primary turret (LIFT-1), from the turret packet. No client classes
 * here (it is reached from the block entity's read); the client handler asks {@link #holds} with the local player's
 * id to swallow its block clicks while it holds a rope. Top-level class.
 */
public final class CraneRopeHolding {

	private static final Map<BlockPos, Set<UUID>> HOLDERS = new ConcurrentHashMap<>();

	private CraneRopeHolding() {}

	public static void noteSync(BlockPos telPos, ListTag hooks) {
		Set<UUID> who = ConcurrentHashMap.newKeySet();
		for (int i = 0; i < hooks.size(); i++) {
			ListTag holders = hooks.getCompound(i).getList("Holders", Tag.TAG_COMPOUND);
			for (int k = 0; k < holders.size(); k++) {
				CompoundTag h = holders.getCompound(k);
				if (h.hasUUID("P")) {
					who.add(h.getUUID("P"));
				}
			}
		}
		if (who.isEmpty()) {
			HOLDERS.remove(telPos.immutable());
		} else {
			HOLDERS.put(telPos.immutable(), who);
		}
	}

	public static boolean holds(UUID player) {
		for (Set<UUID> s : HOLDERS.values()) {
			if (s.contains(player)) {
				return true;
			}
		}
		return false;
	}

	/** Leaving a world: nothing held any more. */
	public static void clear() {
		HOLDERS.clear();
	}
}
