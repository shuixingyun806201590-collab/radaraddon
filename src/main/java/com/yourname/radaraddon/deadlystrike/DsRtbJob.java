package com.yourname.radaraddon.deadlystrike;

/**
 * 返航刷新排队项。顶层类，禁止做成内部 record。
 */
public final class DsRtbJob {

	public String dim = "";
	public String ns = "default";
	public String name = "";
	public double x;
	public double y;
	public double z;
	public double yawRad;
	public long dueTick;
	public boolean spawned;
	public DsGraphProgram graph;
	public DsEngagePolicy policy;
	public boolean air;
	public boolean bomber;
	public String assetId = "";
	public int assetRevision;
	public String brainText = "";
	public long oldShipId;
	public long[] seenIds;
}
