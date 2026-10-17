package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 滞后追踪第一版可配置默认（FOX3 / AcmEnergy.fighter）。未经飞行对照不得当已定标。
 * 顶层类，勿写内部类型。
 */
public final class AcmLagParams {

	public double trackFresh = 10.0;
	public double rangeMin = 200.0;
	public double rangeMax = 700.0;
	public double aspectMax = 60.0;
	public double turnEnterDeg = 15.0;
	public double closureMin = 10.0;
	public double bleedMin = 6.0;
	public double aglMin = 80.0;
	public long coolTicks = 80L;
	public double enemyHorizMin = 8.0;
	public double backM = 70.0;
	public int aimUpdateTicks = 4;
	public double smoothTicks = 10.0;
	public double bankDeg = 55.0;
	public double fpaMax = 10.0;
	public double throttleFrac = 0.90;
	public long maxTicks = 120L;
	public double recoverRangeMin = 250.0;
	public double recoverRangeMax = 500.0;
	public double recoverAspect = 30.0;
	public double recoverClosureMin = -5.0;
	public double recoverClosureMax = 10.0;
	public int recoverHold = 10;
	public double farRange = 900.0;
	public int farHold = 20;
	public double collideNow = 120.0;
	public double collidePred = 60.0;
	public double collideSec = 2.0;
	public double slowMargin = 8.0;
	public double aglExit = 80.0;
	public long staleTicks = 20L;
	public double reverseExitDeg = 60.0;

	public static AcmLagParams forEnergy(AcmEnergy en) {
		return new AcmLagParams();
	}
}
