package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 高悠悠第一版可配置默认（FOX3 / AcmEnergy.fighter）。速度门按机体现算，不改飞机性能。
 * 未经飞行对照不得当已定标。顶层类，勿写内部类型。
 */
public final class AcmHighYoyoParams {

	public double trackFresh = 10.0;
	public double rangeMin = 150.0;
	public double rangeMax = 600.0;
	public double aspectMax = 45.0;
	public double closureMin = 12.0;
	/** 放宽到 20 s，使「后方 300、接近约 14」的对照场景能进；稿 6 s 对本机过苛。 */
	public double etaMaxSec = 20.0;
	public double aglMin = 120.0;
	public long coolTicks = 120L;
	public double enemyHorizMin = 8.0;
	public double backA = 80.0;
	public double upA = 40.0;
	public int aimUpdateTicks = 4;
	public double climbFpa = 20.0;
	public double bankDeg = 60.0;
	public double throttleA = 0.80;
	public long phaseATicks = 60L;
	public double toBClosure = 8.0;
	public double toBAltAdv = 40.0;
	public double climbCap = 50.0;
	public double backB = 100.0;
	public double upB = 12.0;
	public double diveFpa = -15.0;
	public double throttleB = 0.85;
	public long phaseBTicks = 80L;
	public double recoverRangeMin = 180.0;
	public double recoverRangeMax = 500.0;
	public double recoverAspect = 60.0;
	public double recoverClosureMin = -8.0;
	public double recoverClosureMax = 12.0;
	public int recoverHold = 10;
	public double slowMargin = 8.0;
	public double aglExit = 80.0;
	public double collideNow = 100.0;
	public double collidePred = 60.0;
	public double collideSec = 2.0;
	public long staleTicks = 20L;
	public double reverseExitDeg = 60.0;
	public long maxTicks = 140L;

	public static AcmHighYoyoParams forEnergy(AcmEnergy en) {
		AcmHighYoyoParams p = new AcmHighYoyoParams();
		if (en == null) {
			return p;
		}
		return p;
	}
}
