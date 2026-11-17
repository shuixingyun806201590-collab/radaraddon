package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * PC-7: the jump lights found round one cable (StaticLineHooks.light / lightsNear): where they are (the cable's frame),
 * when they were looked for and when someone last asked. Server only, never synced or saved. Top-level class.
 */
public final class StaticLineLights {
	public List<BlockPos> lights = List.of();
	public long scanned = Long.MIN_VALUE / 2;
	public long asked;
}
