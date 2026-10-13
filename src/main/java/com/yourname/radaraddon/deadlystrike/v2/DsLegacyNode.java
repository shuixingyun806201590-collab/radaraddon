package com.yourname.radaraddon.deadlystrike.v2;

/** One saved node. Edges and the parameter value stay on the node. */
public final class DsLegacyNode {
	public final int id;
	public final String kind;
	public final int next;
	public final int alt;
	public final float arg;
	public final int arg0;
	public final int arg1;

	public DsLegacyNode(int id, String kind, int next, int alt, float arg) {
		this(id, kind, next, alt, arg, 0, 0);
	}

	public DsLegacyNode(int id, String kind, int next, int alt, float arg, int arg0, int arg1) {
		this.id = id;
		this.kind = kind == null ? "" : kind;
		this.next = next;
		this.alt = alt;
		this.arg = arg;
		this.arg0 = arg0;
		this.arg1 = arg1;
	}
}
