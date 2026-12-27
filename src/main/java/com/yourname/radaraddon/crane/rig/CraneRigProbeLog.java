package com.yourname.radaraddon.crane.rig;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RIG-4 / RIG-5 / RIG-P (user 11-03: "你打了探针没有？我发你log有用吗"): the flat crane's probe lines,
 * {@code [crane-rig] <topic> base (x y z) ...}. Holds only the switch ({@code /radar_crane_rig probe on|off}: server
 * static, not saved, on after a restart; a client in multiplayer always logs, single player shares the switch), the
 * warn-once set and the formatters below. Rate limits and counters are fields of the callers, which check {@link #on()}
 * and their limit before calling. A probe method only reads its arguments and logs; its own failure is logged once.
 * Top-level class.
 */
public final class CraneRigProbeLog {

	private static final Logger LOG = LogUtils.getLogger();
	private static volatile boolean on = true;
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
	/** Event lines of one joint (stall / clear) at most this often (ticks). */
	public static final long JOINT_TICKS = 40L;
	/** Periodic lines (joints while moving, lift) at most this often per base (ticks). */
	public static final long PERIOD_TICKS = 40L;
	/** Client re-snap lines at most this often per base (ticks). */
	public static final long RESYNC_TICKS = 40L;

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

	/**
	 * Always (not behind the switch): an assembly / putting back that threw, in full, so it can be fixed - the base keeps
	 * the server running and reports the failure instead (11-04: a throw in the block entity tick crashed the game).
	 */
	public static void error(BlockPos base, String what, Throwable t) {
		LOG.error("[crane-rig] {} base {} threw - please send this log", what, base.toShortString(), t);
	}

	public static void warnOnce(String what, Throwable t) {
		if (WARNED.add(what)) {
			LOG.warn("[crane-rig] {} failed: {}", what, t.toString(), t);
		}
	}

	// ---- RIG-1: assembly, disassembly, claims ----------------------------------------------------------------------

	/** An assembled crane: blocks, glue, reversed boom sections turned, every part. */
	public static void assembled(BlockPos base, String facing, long ship, int blocks, int glue, int turned, List<CraneRigPart> table,
			int[] partBlocks) {
		StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "facing %s ship %d blocks %d glue %d turned %d parts %d:",
				facing, ship, blocks, glue, turned, table.size()));
		for (int i = 0; i < table.size(); i++) {
			CraneRigPart p = table.get(i);
			sb.append(String.format(Locale.ROOT, " | %d %s parent %d pivot %s blocks %d up %d slide %d", i, kind(p.kind), p.parent,
					p.pivotRel.toShortString(), i < partBlocks.length ? partBlocks[i] : -1, p.up, p.maxSlide));
			if (p.back != 0) {
				sb.append(" back ").append(p.back); // GAN-1: a trolley's travel back
			}
		}
		line("assemble", base, sb.toString());
	}

	public static void assembleFailed(BlockPos base, String why) {
		line("assemble", base, "failed: " + why);
	}

	/** Disassembly: the snapped slew, which rows were present / missing / lost, where each went, or the refusal. */
	public static void disassembled(BlockPos base, double slew, double snapped, List<Integer> present, List<String> missing,
			List<Integer> lost, boolean refused, List<String> anchors) {
		line("disassemble", base, String.format(Locale.ROOT, "%s slew %.1f -> %.1f present %s missing %s lost %s anchors %s",
				refused ? "refused (parts_missing)" : "done", slew, snapped, present, missing, lost, anchors));
	}

	/** A part claimed by its base for the first time this session (server or client). */
	public static void claimed(BlockPos base, int row, UUID part, int entityId, boolean client) {
		line("claim", base, String.format(Locale.ROOT, "row %d part %s entity %d (%s)", row, part, entityId, client ? "client" : "server"));
	}

	public static void orphan(BlockPos owner, int entityId) {
		line("claim", owner, String.format(Locale.ROOT, "orphan part entity %d: no valid owner, discarded without restoring blocks", entityId));
	}

	// ---- RIG-2: joints, client re-snaps -----------------------------------------------------------------------------

	/** Every joint in one line (value, target, speed, limits, stall), with what caused it. */
	public static void joints(BlockPos base, String source, CraneRigServo s) {
		StringBuilder sb = new StringBuilder(source).append(':');
		for (int i = 0; i < s.size(); i++) {
			int k = s.kind(i);
			sb.append(" | ").append(i).append(' ').append(kind(k)).append(' ').append(num(k, s.value(i))).append(" -> ")
					.append(num(k, s.target(i))).append(" @").append(String.format(Locale.ROOT, "%.2f", s.speed(i))).append(" [")
					.append(lim(k, s.min(i))).append(", ").append(lim(k, s.max(i))).append(']');
			if (s.stalled(i)) {
				sb.append(" stall ").append(num(k, s.stallAt(i))).append(s.stallDir(i) > 0 ? "+" : "-");
			}
		}
		line("joints", base, sb.toString());
	}

	/** Client: joints taken from the server's packet (bit i of {@code mask}), with the values they had and the threshold. */
	public static void resync(BlockPos base, int mask, double[] before, CraneRigServo now, int skipped) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < now.size(); i++) {
			if ((mask & (1 << i)) != 0) {
				int k = now.kind(i);
				sb.append(" | ").append(i).append(' ').append(kind(k)).append(" client ")
						.append(i < before.length ? num(k, before[i]) : "?").append(" server ").append(num(k, now.value(i)))
						.append(" threshold ").append(num(k, now.threshold(i)));
			}
		}
		line("resync", base, "re-snapped" + sb + (skipped > 0 ? " (+" + skipped + " more since the last line)" : ""));
	}

	public static void heartbeat(BlockPos base, boolean holding, int quiet) {
		line("resync", base, holding ? "no packet for " + quiet + " ticks while moving: holding" : "packet again: moving on");
	}

	// ---- RIG-3: drive ---------------------------------------------------------------------------------------------------

	public static void drive(BlockPos base, int source, float from, float to, float shaft, int axisSign) {
		line("drive", base, String.format(Locale.ROOT, "%s rpm %.1f -> %.1f (its face shaft %.1f, axis sign %d)", kind(source), from, to,
				shaft, axisSign));
	}

	public static void driveLink(BlockPos drive, String channel, String target) {
		line("drive", drive, String.format(Locale.ROOT, "drive block channel %s linked to %s", channel, target));
	}

	public static void driveStress(BlockPos drive, float impact, double loadKg) {
		line("drive", drive, String.format(Locale.ROOT, "drive block stress %.3f SU/RPM (lifted %.0f kg)", impact, loadKg));
	}

	// ---- RIG-4: stall ---------------------------------------------------------------------------------------------------

	/** A joint stalled (where, where it wanted to go, what is in the way, what the probe cost). */
	public static void stall(BlockPos base, int row, int kind, double at, double wanted, CraneRigProbe.Result r) {
		line("stall", base, String.format(Locale.ROOT,
				"joint %d %s stopped at %s (wanted %s): %s | faces %d samples %d rays %d%s %.0fus", row, kind(kind), num(kind, at),
				num(kind, wanted), r.why(), r.leading(), r.samples(), r.rays(), r.truncated() ? " (rays capped)" : "",
				r.nanos() / 1000.0));
	}

	/** A stalled joint's way is clear again (or its stall fell on its limit). */
	public static void clear(BlockPos base, int row, int kind, double at, long ticks, String why) {
		line("clear", base, String.format(Locale.ROOT, "joint %d %s free at %s after %d ticks: %s", row, kind(kind),
				num(kind, at), ticks, why));
	}

	// ---- RIG-5: take-up --------------------------------------------------------------------------------------------

	public static void takeUp(BlockPos base, int row, boolean taking) {
		line("lift", base, String.format(Locale.ROOT, "hook %d %s taking up its slings", row, taking ? "started" : "stopped"));
	}

	// ---- formatters ---------------------------------------------------------------------------------------------------

	static String kind(int kind) {
		return kind >= 0 && kind < CraneRigCommands.KIND.length ? CraneRigCommands.KIND[kind] : "?";
	}

	/** Angles 1 decimal, lengths 3. */
	static String num(int kind, double v) {
		return CraneRigServo.angular(kind) ? String.format(Locale.ROOT, "%.1f", v) : String.format(Locale.ROOT, "%.3f", v);
	}

	static String lim(int kind, double v) {
		return Double.isInfinite(v) ? (v < 0 ? "-inf" : "inf") : num(kind, v);
	}
}
