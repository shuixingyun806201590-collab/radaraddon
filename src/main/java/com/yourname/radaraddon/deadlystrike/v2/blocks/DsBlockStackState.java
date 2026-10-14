package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Cursor of one stack. Saved with the unit; reset when the compiled plan changes. */
public final class DsBlockStackState {
	int pc;
	long waitUntil = Long.MIN_VALUE;
	long holdUntil = Long.MIN_VALUE;
	int holdPc = -1;
	/** Action requested this tick and not yet settled: retried if it never is. */
	int pendingPc = -1;
	long pendingTick = Long.MIN_VALUE;
	/** Where this tick's run began; a denied action rewinds here so its conditions are asked again. */
	int runStartPc;
	/** Memory written in this tick's run: name, value before, value written. Not saved. */
	final List<String> undoNames = new ArrayList<>();
	final List<Double> undoBefore = new ArrayList<>();
	final List<Double> undoAfter = new ArrayList<>();

	void begin() {
		runStartPc = pc;
		undoNames.clear();
		undoBefore.clear();
		undoAfter.clear();
	}

	void wrote(String name, double before, double after) {
		undoNames.add(name);
		undoBefore.add(before);
		undoAfter.add(after);
	}

	/** Denied: back to the run start, undoing our writes unless another stack has since changed the value. */
	void rewind(Map<String, Double> vars) {
		for (int i = undoNames.size() - 1; i >= 0; i--) {
			Double now = vars.get(undoNames.get(i));
			if (now != null && now.doubleValue() == undoAfter.get(i)) vars.put(undoNames.get(i), undoBefore.get(i));
		}
		pc = runStartPc;
		pendingPc = -1;
		begin();
	}

	void reset() {
		pc = 0;
		waitUntil = Long.MIN_VALUE;
		holdUntil = Long.MIN_VALUE;
		holdPc = -1;
		pendingPc = -1;
		pendingTick = Long.MIN_VALUE;
		begin();
	}
}
