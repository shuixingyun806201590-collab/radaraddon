package com.yourname.radaraddon.deadlystrike.v2;

/** One stateful step of a saved graph. The cursor and variables belong to this step. */
public final class DsGraphStep {
	public final DsActionKind action;
	public final int cursor;
	public final long waitUntil;
	public final String memory;
	public final float arg;

	public DsGraphStep(DsActionKind action, int cursor, long waitUntil, String memory, float arg) {
		this.action = action;
		this.cursor = cursor;
		this.waitUntil = waitUntil;
		this.memory = memory == null ? "" : memory;
		this.arg = arg;
	}
}
