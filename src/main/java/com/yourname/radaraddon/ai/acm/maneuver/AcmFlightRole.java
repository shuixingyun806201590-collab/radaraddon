package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 编队角色：本机在队内的序号、长/僚、搭档、分侧、错层高度。顶层类，勿写内部类型。
 */
public final class AcmFlightRole {

	/** 本机在本队（按 ship id 升序）的序号。 */
	public final int ordinal;
	public final boolean leader;
	/** 是否有搭档（双机）。 */
	public final boolean twoShip;
	/** 搭档最近状态，单机为 null。 */
	public final AcmFlightEntry partner;
	/** 分侧 ±1：双机两人必相反。 */
	public final int side;
	/** 错层高度（格）。 */
	public final double altOffset;

	public AcmFlightRole(int ordinal, boolean leader, boolean twoShip, AcmFlightEntry partner, int side,
						 double altOffset) {
		this.ordinal = ordinal;
		this.leader = leader;
		this.twoShip = twoShip;
		this.partner = partner;
		this.side = side;
		this.altOffset = altOffset;
	}
}
