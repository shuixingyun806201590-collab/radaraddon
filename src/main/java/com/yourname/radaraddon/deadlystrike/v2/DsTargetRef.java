package com.yourname.radaraddon.deadlystrike.v2;

/** One target. Ground task and air defense do not share a single global id. */
public final class DsTargetRef {
	public final String dimension;
	public final String kind;
	public final String id;
	public final long seenAt;
	public final boolean alive;
	public final boolean friendly;

	public DsTargetRef(String dimension, String kind, String id, long seenAt, boolean alive, boolean friendly) {
		this.dimension = dimension == null ? "" : dimension;
		this.kind = kind == null ? "" : kind;
		this.id = id == null ? "" : id;
		this.seenAt = seenAt;
		this.alive = alive;
		this.friendly = friendly;
	}

	public boolean usable(String here, long now) {
		return alive && !friendly && !id.isBlank() && dimension.equals(here) && now >= seenAt && now - seenAt <= 40;
	}
}
