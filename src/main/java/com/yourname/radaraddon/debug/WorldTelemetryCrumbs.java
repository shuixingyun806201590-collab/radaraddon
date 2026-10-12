package com.yourname.radaraddon.debug;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Sentry 式面包屑：内存环 64，崩/卡时整段倒进文件和 crash-report。 */
public final class WorldTelemetryCrumbs {

	public static final int CAP = 64;
	private static final DateTimeFormatter ISO =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

	private static final ArrayDeque<WorldTelemetryCrumb> RING = new ArrayDeque<>(CAP + 2);
	private static final Object LOCK = new Object();

	private WorldTelemetryCrumbs() {}

	public static void push(long ts, String cat, String lvl, String err, String loc, String msg) {
		WorldTelemetryCrumb c = new WorldTelemetryCrumb(ts,
				nz(cat, "?"),
				nz(lvl, "INFO"),
				nz(err, "OK"),
				nz(loc, "?"),
				clip(msg, 160));
		synchronized (LOCK) {
			RING.addLast(c);
			while (RING.size() > CAP) {
				RING.removeFirst();
			}
		}
	}

	public static List<WorldTelemetryCrumb> snapshot(int max) {
		synchronized (LOCK) {
			int n = Math.min(Math.max(0, max), RING.size());
			List<WorldTelemetryCrumb> out = new ArrayList<>(n);
			int skip = RING.size() - n;
			int i = 0;
			for (WorldTelemetryCrumb c : RING) {
				if (i++ < skip) continue;
				out.add(c);
			}
			return out;
		}
	}

	public static String dumpText(int max) {
		List<WorldTelemetryCrumb> list = snapshot(max);
		if (list.isEmpty()) return "(no crumbs)";
		StringBuilder sb = new StringBuilder(list.size() * 80);
		for (WorldTelemetryCrumb c : list) {
			if (sb.length() > 0) sb.append('\n');
			sb.append(ISO.format(Instant.ofEpochMilli(c.ts())))
					.append(' ').append(c.lvl())
					.append(' ').append(c.cat())
					.append('/').append(c.err())
					.append(' ').append(c.loc())
					.append(" | ").append(c.msg());
		}
		return sb.toString();
	}

	public static String dumpJsonArray(int max) {
		List<WorldTelemetryCrumb> list = snapshot(max);
		StringBuilder sb = new StringBuilder(list.size() * 96 + 2);
		sb.append('[');
		for (int i = 0; i < list.size(); i++) {
			if (i > 0) sb.append(',');
			WorldTelemetryCrumb c = list.get(i);
			sb.append('{');
			sb.append("\"ts\":").append(c.ts());
			sb.append(",\"iso\":\"").append(AgentDebugLog.esc(ISO.format(Instant.ofEpochMilli(c.ts())))).append('"');
			sb.append(",\"lvl\":\"").append(AgentDebugLog.esc(c.lvl())).append('"');
			sb.append(",\"cat\":\"").append(AgentDebugLog.esc(c.cat())).append('"');
			sb.append(",\"err\":\"").append(AgentDebugLog.esc(c.err())).append('"');
			sb.append(",\"loc\":\"").append(AgentDebugLog.esc(c.loc())).append('"');
			sb.append(",\"msg\":\"").append(AgentDebugLog.esc(c.msg())).append('"');
			sb.append('}');
		}
		sb.append(']');
		return sb.toString();
	}

	private static String nz(String s, String d) {
		return s == null || s.isBlank() ? d : s;
	}

	private static String clip(String s, int max) {
		if (s == null) return "";
		String t = AgentDebugLog.strip(s);
		return t.length() <= max ? t : t.substring(0, max);
	}
}
