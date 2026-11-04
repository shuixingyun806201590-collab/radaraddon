package com.yourname.radaraddon.crane.rig;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RIG-4 / RIG-P (user 11-03: "你打了探针没有？我发你log有用吗"): the flat crane's probe lines, {@code [crane-rig] <topic>
 * base (x y z) ...}. Holds only the switch ({@code /radar_crane_rig probe on|off}, server static, not saved, on after a
 * restart; a client in multiplayer always logs, single player shares the switch), the warn-once set and the formatters;
 * rate limits and counters are fields of the callers. Callers check {@link #on()} and their limit before building a
 * line. A probe never changes anything; its own failure is logged once. Top-level class.
 */
public final class CraneRigProbeLog {

	private static final Logger LOG = LogUtils.getLogger();
	private static volatile boolean on = true;
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
	/** Event lines of one joint (stall / clear) at most this often (ticks). */
	public static final long JOINT_TICKS = 40L;

	private CraneRigProbeLog() {}

	public static boolean on() {
		return on;
	}

	public static void setOn(boolean value) {
		on = value;
	}

	/** Server stopped: switch back on, warnings forgotten. */
	static void reset() {
		on = true;
		WARNED.clear();
	}

	public static void line(String topic, BlockPos base, String text) {
		try {
			LOG.info("[crane-rig] {} base {} {}", topic, base.toShortString(), text);
		} catch (Throwable t) {
			warnOnce("probe line " + topic, t);
		}
	}

	public static void warnOnce(String what, Throwable t) {
		if (WARNED.add(what)) {
			LOG.warn("[crane-rig] {} failed: {}", what, t.toString(), t);
		}
	}

	/** RIG-4: a joint stalled (where, where it wanted to go, what is in the way, what the probe cost). */
	public static void stall(BlockPos base, int row, int kind, double at, double wanted, CraneRigProbe.Result r) {
		line("stall", base, String.format(Locale.ROOT,
				"joint %d %s stopped at %s (wanted %s): %s | faces %d samples %d rays %d%s %.0fus", row, kind(kind), num(kind, at),
				num(kind, wanted), r.why(), r.leading(), r.samples(), r.rays(), r.truncated() ? " (rays capped)" : "",
				r.nanos() / 1000.0));
	}

	/** RIG-4: a stalled joint's way is clear again (or its stall fell on its limit). */
	public static void clear(BlockPos base, int row, int kind, double at, long ticks, String why) {
		line("clear", base, String.format(Locale.ROOT, "joint %d %s free at %s after %d ticks: %s", row, kind(kind),
				num(kind, at), ticks, why));
	}

	static String kind(int kind) {
		return kind >= 0 && kind < CraneRigCommands.KIND.length ? CraneRigCommands.KIND[kind] : "?";
	}

	/** Angles 1 decimal, lengths 3. */
	static String num(int kind, double v) {
		return CraneRigServo.angular(kind) ? String.format(Locale.ROOT, "%.1f", v) : String.format(Locale.ROOT, "%.3f", v);
	}
}
