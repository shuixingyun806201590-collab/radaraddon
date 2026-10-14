package com.yourname.radaraddon.deadlystrike;

/** One workbench payment stored with the world. Money does not move when this object is created. */
public final class DsPaymentRecord {
	public final String requestId;
	public final String player;
	public final String kind;
	public int price;
	public long shipId;
	public long oldShipId;
	public String phase = "SETTLED";
	public long gameTime;
	public String note = "";
	public String companions = "";
	public String hullHash = "";
	public String assetId = "";
	public int revision;
	public String dimension = "";

	public DsPaymentRecord(String requestId, String player, String kind) {
		this.requestId = requestId == null ? "" : requestId;
		this.player = player == null ? "" : player;
		this.kind = kind == null ? "SPAWN" : kind;
	}
}
