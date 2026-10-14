package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Per-unit program state: stack cursors and named memory. Text form is bounded and versioned; a different
 * plan hash resets cursors (the blocks changed) but keeps memory values whose names still exist.
 */
public final class DsBlockVmState {
	String planHash = "";
	long lastTick = Long.MIN_VALUE;
	final List<DsBlockStackState> stacks = new ArrayList<>();
	final Map<String, Double> vars = new TreeMap<>();
	transient List<DsBlockEmit> lastEmits = List.of();

	public double var(String name) {
		return vars.getOrDefault(name, 0.0);
	}

	public boolean unused() {
		return planHash.isEmpty();
	}

	public int pc(int stack) {
		return stack < stacks.size() ? stacks.get(stack).pc : -1;
	}

	public String save() {
		StringBuilder out = new StringBuilder("S1|").append(planHash).append('|');
		boolean first = true;
		for (Map.Entry<String, Double> v : vars.entrySet()) {
			if (!first) out.append(',');
			first = false;
			out.append(v.getKey()).append('=').append(DsBlockCodec.number(v.getValue()));
		}
		out.append('|');
		for (int i = 0; i < stacks.size(); i++) {
			DsBlockStackState s = stacks.get(i);
			if (i > 0) out.append(';');
			out.append(s.pc).append(',').append(s.waitUntil).append(',').append(s.holdUntil).append(',').append(s.holdPc);
		}
		return out.toString();
	}

	/** Never throws; malformed text yields a fresh state. */
	public static DsBlockVmState load(String text) {
		DsBlockVmState state = new DsBlockVmState();
		if (text == null || text.length() > 8192 || !text.startsWith("S1|")) return state;
		String[] parts = text.split("\\|", -1);
		if (parts.length != 4) return state;
		try {
			DsBlockVmState parsed = new DsBlockVmState();
			parsed.planHash = parts[1];
			if (!parts[2].isEmpty()) {
				for (String kv : parts[2].split(",", -1)) {
					int eq = kv.indexOf('=');
					String name = eq > 0 ? kv.substring(0, eq) : "";
					double value = Double.parseDouble(kv.substring(eq + 1));
					if (!DsBlockCodec.validName(name) || !Double.isFinite(value) || parsed.vars.size() >= DsBlockCompiler.MAX_VARIABLES) {
						return state;
					}
					parsed.vars.put(name, value);
				}
			}
			if (!parts[3].isEmpty()) {
				String[] rows = parts[3].split(";", -1);
				if (rows.length > DsBlockCodec.MAX_STACKS) return state;
				for (String row : rows) {
					String[] f = row.split(",", -1);
					if (f.length != 4) return state;
					DsBlockStackState s = new DsBlockStackState();
					s.pc = Integer.parseInt(f[0]);
					s.waitUntil = Long.parseLong(f[1]);
					s.holdUntil = Long.parseLong(f[2]);
					s.holdPc = Integer.parseInt(f[3]);
					parsed.stacks.add(s);
				}
			}
			return parsed;
		} catch (RuntimeException ex) {
			return state;
		}
	}
}
