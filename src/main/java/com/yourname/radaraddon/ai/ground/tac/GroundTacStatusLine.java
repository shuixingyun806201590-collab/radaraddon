package com.yourname.radaraddon.ai.ground.tac;

import java.util.Locale;

/**
 * GV-21 P4 (user 11-14 "坦克在城市里面机动还是很拉跨", with a log that said nothing about the tanks): one NDJSON line of what an AI tank is
 * doing - where, how fast, its mode and the planner's reason, its target (range, in sight), why the gun does not fire, where it drives to
 * (goal, firing spot), the nav's state (route status / length / progress, partial, stuck events), health, rounds fired. The game writes it
 * into the world telemetry ({@code saves/<world>/radaraddon/telemetry}); {@code ev} says why the line was written. Pure, top-level.
 */
public final class GroundTacStatusLine {
	private GroundTacStatusLine() {
	}

	/**
	 * @param ev        "tick" (periodic), "mode" (mode changed), "shot", "hit"
	 * @param routeLen  NaN when the nav has no route
	 */
	public static String json(String ev, long ship, String unit, GroundPicture p, GroundMemory m, GroundOrder o, GroundTacRules rules, long now,
			int navMode, int routeStatus, double routeLen, double routeProg, boolean partial, int stuck, int ammo, String gunBlock, int shots) {
		StringBuilder sb = new StringBuilder(420);
		sb.append("{\"t\":\"gv_tank\",\"ev\":");
		str(sb, ev);
		sb.append(",\"ship\":").append(ship).append(",\"unit\":");
		str(sb, unit == null ? "" : unit);
		sb.append(",\"gt\":").append(now);
		sb.append(String.format(Locale.ROOT, ",\"pos\":[%.1f,%.1f,%.1f],\"v\":%.2f,\"hdg\":%.0f,\"hp\":%.2f", p.x, p.y, p.z, p.speed, Math.toDegrees(p.heading), p.hp));
		sb.append(",\"immobile\":").append(p.immobile);
		sb.append(",\"rank\":").append(p.rank).append(",\"mates\":").append(p.mates);
		sb.append(",\"mode\":");
		str(sb, m.mode == null ? "" : m.mode.name());
		sb.append(",\"why\":");
		str(sb, o.why);
		GroundTrack t = m.target();
		sb.append(",\"tgt\":").append(t == null ? 0 : t.id);
		if (t != null) {
			sb.append(String.format(Locale.ROOT, ",\"tgtR\":%.0f,\"tgtKind\":%d,\"tgtVis\":%b,\"tgtAge\":%d,\"tgtShared\":%b,\"tgtHeard\":%b", Math.hypot(t.x - p.x, t.z - p.z), t.kind,
					t.visible(now, rules.losHold), t.age(now), t.shared, t.heard));
		}
		sb.append(",\"fire\":").append(o.fire).append(",\"gate\":");
		str(sb, m.fireGate);
		sb.append(",\"gun\":");
		str(sb, gunBlock);
		sb.append(",\"ammo\":").append(ammo).append(",\"shots\":").append(shots);
		sb.append(",\"suppress\":").append(m.suppressShots).append(",\"coax\":").append(m.coaxRounds);
		num(sb, "goal", m.goalX, m.goalZ);
		num(sb, "spot", m.firePosX, m.firePosZ);
		sb.append(",\"spotHullDown\":").append(m.firePosHullDown).append(",\"approach\":").append(m.firePosApproach);
		sb.append(",\"nav\":{\"mode\":").append(navMode).append(",\"route\":").append(routeStatus);
		if (!Double.isNaN(routeLen)) sb.append(String.format(Locale.ROOT, ",\"len\":%.0f,\"prog\":%.0f", routeLen, routeProg));
		sb.append(",\"partial\":").append(partial).append(",\"stuck\":").append(stuck);
		sb.append(",\"arrived\":").append(p.navArrived).append(",\"failed\":").append(p.navFailed).append('}');
		sb.append(",\"scoots\":").append(m.scoots).append(",\"breaks\":").append(m.breaks).append(",\"peeks\":").append(m.peeks);
		sb.append('}');
		return sb.toString();
	}

	private static void num(StringBuilder sb, String key, double x, double z) {
		sb.append(",\"").append(key).append("\":");
		if (Double.isNaN(x) || Double.isNaN(z)) sb.append("null");
		else sb.append(String.format(Locale.ROOT, "[%.1f,%.1f]", x, z));
	}

	/** A JSON string (quotes, backslashes and control characters escaped). */
	static void str(StringBuilder sb, String s) {
		sb.append('"');
		if (s != null) {
			for (int i = 0; i < s.length(); i++) {
				char c = s.charAt(i);
				if (c == '"' || c == '\\') sb.append('\\').append(c);
				else if (c < 0x20) sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
				else sb.append(c);
			}
		}
		sb.append('"');
	}
}
