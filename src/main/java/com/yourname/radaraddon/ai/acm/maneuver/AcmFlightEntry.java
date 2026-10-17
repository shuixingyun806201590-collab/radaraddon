package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 编队板上一架机的最近状态（只来自本队自己的大脑调用 = 合法的队内数据链）。顶层类，勿写内部类型。
 */
public final class AcmFlightEntry {

	public final long shipId;
	public int team;
	public long tick;
	public AcmVec pos = AcmVec.ZERO;
	public AcmVec nose = AcmVec.NORTH;
	public double speed;
	/** 最近一次执行的 BFM 机动（0 = 不在近距）。 */
	public int bfmMode;
	public long targetId;
	public boolean engaged;
	public boolean weaponSolve;
	public boolean inbound;

	public AcmFlightEntry(long shipId) {
		this.shipId = shipId;
	}
}
