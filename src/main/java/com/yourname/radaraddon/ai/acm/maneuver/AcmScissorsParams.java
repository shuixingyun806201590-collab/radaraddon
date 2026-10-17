package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 水平剪刀第一版可配置默认（FOX3 / AcmEnergy.fighter）。不是导弹规避。未经飞行对照不得当已定标。
 * 顶层类，勿写内部类型。
 */
public final class AcmScissorsParams {

	public double trackFresh = 10.0;
	public double rangeMin = 180.0;
	public double rangeMax = 500.0;
	public double ataMin = 140.0;
	public double hisAtaMax = 25.0;
	public double closureMin = 10.0;
	public double aglMin = 120.0;
	public long coolTicks = 120L;
	public double bankDeg = 60.0;
	public double turnDeg = 50.0;
	public double headingArrive = 10.0;
	public double holdAlt = 40.0;
	public double fpaMax = 10.0;
	public double throttleFrac = 0.85;
	public long phaseTicks = 50L;
	public double reverseNeedDeg = 35.0;
	public long reverseGapTicks = 20L;
	public double reverseRangeMin = 120.0;
	public double reverseRangeMax = 500.0;
	public double latHystDeg = 15.0;
	public int maxReversals = 2;
	public long maxTicks = 160L;
	public int observeTicks = 20;
	public double slowMargin = 8.0;
	public double aglExit = 80.0;
	public double collideNow = 100.0;
	public double collidePred = 60.0;
	public double collideSec = 2.0;
	public long staleTicks = 20L;
	public double trailAta = 120.0;
	public double trailHisAta = 35.0;
	public int trailHold = 20;
	public double overshootAlong = 50.0;
	public int overshootHold = 10;
	public double spaceMargin = 20.0;
	public double latPick = 8.0;

	public static AcmScissorsParams forEnergy(AcmEnergy en) {
		return new AcmScissorsParams();
	}
}
