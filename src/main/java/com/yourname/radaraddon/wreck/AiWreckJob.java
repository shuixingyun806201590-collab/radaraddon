package com.yourname.radaraddon.wreck;

import net.minecraft.server.level.ServerLevel;

/** 分 tick 摆方块。顶层类。 */
public final class AiWreckJob {

	public final ServerLevel level;
	public final AiWreckSite site;
	public final int[] x;
	public final int[] y;
	public final int[] z;
	public final int[] stateId;
	public final byte[] kind;
	public final boolean[] inside;
	public int cursor;

	public AiWreckJob(ServerLevel level, AiWreckSite site, int[] x, int[] y, int[] z, int[] stateId,
			byte[] kind, boolean[] inside) {
		this.level = level;
		this.site = site;
		this.x = x;
		this.y = y;
		this.z = z;
		this.stateId = stateId;
		this.kind = kind;
		this.inside = inside;
	}

	public boolean done() {
		return cursor >= x.length;
	}
}
