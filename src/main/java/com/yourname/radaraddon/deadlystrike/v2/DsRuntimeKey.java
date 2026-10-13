package com.yourname.radaraddon.deadlystrike.v2;

/** Identity of one running module. A new brain generation rejects old receipts. */
public final class DsRuntimeKey {
	public final String session;
	public final String dimension;
	public final long shipId;
	public final int hostGeneration;
	public final int brainGeneration;
	public final String instanceId;

	public DsRuntimeKey(String session, String dimension, long shipId, int hostGeneration, int brainGeneration, String instanceId) {
		this.session = session == null ? "" : session;
		this.dimension = dimension == null ? "" : dimension;
		this.shipId = shipId;
		this.hostGeneration = hostGeneration;
		this.brainGeneration = brainGeneration;
		this.instanceId = instanceId == null ? "" : instanceId;
	}
}
