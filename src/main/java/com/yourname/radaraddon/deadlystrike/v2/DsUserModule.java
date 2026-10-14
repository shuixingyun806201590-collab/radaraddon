package com.yourname.radaraddon.deadlystrike.v2;

/** One saved revision of a user graph. Later revisions do not rewrite this one. */
public final class DsUserModule {
	public final String id;
	public final int revision;
	public final String graph;

	public DsUserModule(String id, int revision, String graph) {
		this.id = id;
		this.revision = revision;
		this.graph = graph == null ? "" : graph;
	}
}
