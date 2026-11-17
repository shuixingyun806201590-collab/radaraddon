package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.Set;

/**
 * PC-7 (PL-021 R13): the jump lights a drop run has turned green itself (NpcParachutes.greenLight) - a second source next
 * to redstone: a light is green while either says so (JumpLightBlock). Server only, never saved: after a restart a light
 * shows its redstone again until the next run sets it. Cleared when the server stops. Top-level class.
 */
public final class JumpLightAuto {
	private JumpLightAuto() {}

	private static final Set<String> ON = new HashSet<>();

	private static String key(ResourceKey<Level> dim, BlockPos pos) {
		return dim.location() + "@" + pos.asLong();
	}

	public static boolean on(Level level, BlockPos pos) {
		return !level.isClientSide() && ON.contains(key(level.dimension(), pos));
	}

	/** Set or clear the drop run's green on the light at {@code pos}; true if that changed anything. */
	static boolean set(Level level, BlockPos pos, boolean go) {
		String k = key(level.dimension(), pos);
		return go ? ON.add(k) : ON.remove(k);
	}

	public static void clear() {
		ON.clear();
	}
}
