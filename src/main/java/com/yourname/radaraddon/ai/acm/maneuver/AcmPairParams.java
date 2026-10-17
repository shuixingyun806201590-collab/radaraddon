package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 双机夹击 / 夹心第一版可配置默认（FOX3 / AcmEnergy.fighter）。速度门按机体现算，不改飞机性能。
 * 未经双机对照不得当已定标。顶层类，勿写内部类型。
 */
public final class AcmPairParams {

	public long confirmTicks = 20L;
	public long mateFresh = 10L;
	public long mateStale = 20L;
	public long trackFresh = 10L;
	public long trackStale = 20L;
	public long coolTicks = 100L;
	public long roleHold = 40L;
	public long salvoTicks = 40L;
	public long handoffTicks = 20L;
	public int aimUpdateTicks = 4;
	public double holdAlt = 50.0;
	public double speedMinFactor = 1.0;
	public double speedMaxFactor = 1.0;
	public double aglMin = 120.0;
	public double aglExit = 80.0;
	public double slowMargin = 8.0;
	public double collideSec = 2.0;

	public double bracketRangeMin = 800.0;
	public double bracketRangeMax = 2200.0;
	public double bracketFrontDeg = 60.0;
	public double bracketSepMin = 120.0;
	public double bracketSepMax = 500.0;
	public double bracketSpread = 360.0;
	public double bracketSpreadMin = 280.0;
	public double bracketSpreadMax = 440.0;
	public double bracketYaw = 25.0;
	public double bracketSpeed = 52.0;
	public long bracketSpreadTicks = 80L;
	public double bracketAbortRange = 500.0;
	public double bracketNear = 220.0;
	public double bracketLat = 160.0;
	public double bracketApproachSepMin = 280.0;
	public double bracketApproachSepMax = 800.0;
	public long bracketApproachTicks = 120L;
	public long bracketMaxTicks = 240L;
	public double bracketFarSep = 900.0;
	public long bracketFarTicks = 20L;
	public double bracketCloseNow = 80.0;
	public double bracketClosePred = 50.0;

	public double sandwichEdMin = 200.0;
	public double sandwichEdMax = 700.0;
	public double sandwichRearCone = 45.0;
	public double sandwichAlign = 30.0;
	public double sandwichCloseMin = 8.0;
	public double sandwichSdMin = 200.0;
	public double sandwichSdMax = 1000.0;
	public double sandwichAglMin = 100.0;
	public double sandwichDYaw = 35.0;
	public double sandwichDSpeed = 52.0;
	public long sandwichDTicks = 50L;
	public double sandwichVetoSep = 80.0;
	public double sandwichBack = 140.0;
	public double sandwichSide = 110.0;
	public double sandwichSSpeed = 60.0;
	public long sandwichSTicks = 100L;
	public double sandwichGunRadius = 80.0;
	public double sandwichGunLook = 1.0;
	public long sandwichChaseTicks = 20L;
	public long sandwichSwapGap = 60L;
	public double sandwichClearCone = 70.0;
	public long sandwichClearTicks = 20L;
	public double sandwichFarSep = 900.0;
	public long sandwichMaxTicks = 160L;

	public static AcmPairParams forEnergy(AcmEnergy en) {
		AcmPairParams p = new AcmPairParams();
		if (en == null) {
			return p;
		}
		p.bracketSpeed = en.vCorner + 6.0;
		if (p.bracketSpeed > en.vMax) {
			p.bracketSpeed = en.vMax;
		}
		p.sandwichDSpeed = p.bracketSpeed;
		p.sandwichSSpeed = en.vMax;
		return p;
	}

	public double speedLo(AcmEnergy en) {
		double lo = en == null ? 46.0 : en.vCorner * speedMinFactor;
		return lo;
	}

	public double speedHi(AcmEnergy en) {
		double hi = en == null ? 60.0 : en.vMax * speedMaxFactor;
		return hi;
	}
}
