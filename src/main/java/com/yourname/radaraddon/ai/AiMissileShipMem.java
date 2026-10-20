package com.yourname.radaraddon.ai;

/**
 * 导弹船每舰状态。顶层类，禁止做成内部类型。
 */
public final class AiMissileShipMem {

	public int mslCool;
	public int salvoLeft;
	public int launchFails;
	public int salvoGap;
	public long tgtId;
	public int smokeCool;
	public int smokeUsed;
	public int smokeLong;
	public long lastSeen;
	public long tickAt;
	public boolean warned;
	/** Learning lease this ship attached itself; returned when the ship is pruned. */
	public com.yourname.radaraddon.deadlystrike.learn.DsLearnLease learnLease;

	public AiMissileShipMem() {
	}
}
