package com.yourname.radaraddon.deadlystrike.v2;

/** Per-instance cursor. Not shared with another copy of the same module. */
public final class DsModuleState {
	public String phase = "INACTIVE";
	public String targetId = "";
	public int chaseTicks;
	public int salvoDone;
	public long waitUntil = Long.MIN_VALUE;
	public boolean suspended;
	public int cursor = -1;
	public String memory = "";
}
