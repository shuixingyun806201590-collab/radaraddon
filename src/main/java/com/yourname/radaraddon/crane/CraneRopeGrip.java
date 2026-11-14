package com.yourname.radaraddon.crane;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * RIG-9: the local player's hold on a crane rope (client thread only; plain fields, no client classes, so common code -
 * ContraptionClimb - can ask it). Which rope (base, row, leg), where its ends and the hook's heading were last tick, and
 * the cooldown after letting go. Cleared on logout and when the player's level changes. Top-level class.
 */
public final class CraneRopeGrip {
	private CraneRopeGrip() {}

	/** The holding player's entity id, -1: none. */
	private static int player = -1;
	@Nullable
	private static Object level;
	private static long base;
	private static int row, leg;
	@Nullable
	private static Vec3 top, bottom;
	private static double heading;
	private static int cooldown;

	public static boolean holdingAny() {
		return player >= 0;
	}

	/** The crane base (BlockPos.asLong) of the rope held. */
	public static long base() {
		return base;
	}

	public static boolean holding(int playerId) {
		return player >= 0 && player == playerId;
	}

	/** Holding, in this level (any other level: let go). */
	public static boolean holding(int playerId, Object lvl) {
		if (holding(playerId) && level != lvl) {
			letGo(0);
		}
		return holding(playerId);
	}

	/** RP-1: the rope held is a rappel anchor's. */
	public static boolean rappel() {
		return player >= 0 && row == CraneRopeSeg.RAPPEL_ROW;
	}

	public static boolean is(CraneRopeSeg s) {
		return s.same(base, row, leg);
	}

	public static void take(int playerId, Object lvl, CraneRopeSeg s) {
		player = playerId;
		level = lvl;
		base = s.base;
		row = s.row;
		leg = s.leg;
		remember(s);
	}

	public static void remember(CraneRopeSeg s) {
		top = s.top;
		bottom = s.bottom;
		heading = s.heading;
	}

	@Nullable
	public static Vec3 top() {
		return top;
	}

	@Nullable
	public static Vec3 bottom() {
		return bottom;
	}

	public static double heading() {
		return heading;
	}

	public static void letGo(int cool) {
		player = -1;
		level = null;
		top = bottom = null;
		cooldown = cool;
	}

	/** One tick of the cooldown; true while it runs. */
	public static boolean cooling() {
		if (cooldown > 0) {
			cooldown--;
			return true;
		}
		return false;
	}

	public static void clear() {
		letGo(0);
	}
}
