package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 本机对目标的相对几何快照（{@link AcmGeometry#relative} 产出）。角度单位度，距离格，速率格/秒。
 * 顶层类，勿写内部类型。
 */
public final class AcmRelative {

	/** 距离（格）。 */
	public final double range;
	/** 天线指向角 ATA：本机机头与视线夹角，0 = 机头正对目标。 */
	public final double ata;
	/** 方位角 aspect：目标航向与本机→目标视线夹角，0 = 本机在其正后方，180 = 迎头。 */
	public final double aspect;
	/** 目标机头对本机的指向角（= 180 − aspect），小 = 他机头指着我。 */
	public final double hisAta;
	/** 航向交叉角（angle-off）：两机航向夹角。 */
	public final double angleOff;
	/** 接近率（格/秒），正为接近。 */
	public final double closure;
	/** 视线角速度（度/拍），纯追踪所需转弯率。 */
	public final double losRate;
	/** 本机→目标单位视线。 */
	public final AcmVec los;
	/** 目标航向是否已知（来自机头或速度）。 */
	public final boolean headingKnown;

	public AcmRelative(double range, double ata, double aspect, double hisAta, double angleOff, double closure,
					   double losRate, AcmVec los, boolean headingKnown) {
		this.range = range;
		this.ata = ata;
		this.aspect = aspect;
		this.hisAta = hisAta;
		this.angleOff = angleOff;
		this.closure = closure;
		this.losRate = losRate;
		this.los = los;
		this.headingKnown = headingKnown;
	}
}
