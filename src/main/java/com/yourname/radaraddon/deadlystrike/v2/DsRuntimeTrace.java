package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** Bounded decision log. It does not grow without a cap. */
public final class DsRuntimeTrace {
	public static final int CAP = 64;
	private final List<String> lines = new ArrayList<>();

	public void add(String line) {
		if (lines.size() >= CAP) {
			lines.remove(0);
		}
		lines.add(line);
	}

	public List<String> lines() {
		return List.copyOf(lines);
	}
}
