package com.yourname.radaraddon.destruction;

import java.util.Locale;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * TC-1 (2026-11-03 terminal-cancel audit): one throttled INFO line for every place a munition reaches its terminal step
 * and does nothing (refused, cancelled, declined, silently returned). Before this, a refused round, an unarmed dud and a
 * blast that hit only air all looked the same in the log. Behaviour is never changed here: callers log, then keep their
 * old return. Top-level class (project rule: no nested types on event/tick paths).
 */
public final class TerminalDiag {
	private TerminalDiag() {}

	/** Logs one throttled line for {@code reason} and returns false (so a guard can read {@code return declined(...)}). */
	public static boolean declined(Entity source, String reason, Vec3 at) {
		long dropped = DiagThrottle.allow("declined:" + reason);
		if (dropped < 0) return false;
		com.yourname.radaraddon.RadarAddonMod.LOGGER.info(line(source, reason, at, dropped));
		return false;
	}

	/** Same, for a point given as three doubles (bread procedures). */
	public static boolean declined(Entity source, String reason, double x, double y, double z) {
		return declined(source, reason, new Vec3(x, y, z));
	}

	/** Free-form throttled line under its own key (no entity at hand). */
	public static void note(String key, String text) {
		long dropped = DiagThrottle.allow("note:" + key);
		if (dropped < 0) return;
		com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[terminal] " + text + " (+" + dropped + " similar)");
	}

	static String line(Entity source, String reason, Vec3 at, long dropped) {
		String type = "none";
		int id = -1, age = -1;
		long launch = 0L;
		if (source != null) {
			try { type = source.getType().toShortString(); } catch (Throwable t) { type = source.getClass().getSimpleName(); }
			id = source.getId();
			age = source.tickCount;
			launch = source.getPersistentData().getLong("launch_ship");
		}
		return format(reason, type, id, age, at == null ? null : new double[] {at.x, at.y, at.z}, launch, dropped);
	}

	/** Pure formatting (tested offline). */
	public static String format(String reason, String type, int id, int age, double[] at, long launchShip, long dropped) {
		String where = at == null ? "null" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", at[0], at[1], at[2]);
		return String.format(Locale.ROOT, "[terminal] declined reason=%s source=%s id=%d age=%d at=%s launchShip=%d (+%d similar)",
				reason, type, id, age, where, launchShip, dropped);
	}
}
