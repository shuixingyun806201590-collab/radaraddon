package com.yourname.radaraddon.ai.acm;

/**
 * 平飞三九保持 + 合一干扰物第一版旋钮（FOX3 / 现有战斗机能量）。
 * 数字是模组试验值，未经飞行对照不得当已定标。顶层类，勿写内部类型。
 */
public final class AcmBeamHoldParams {

	/** 独立开关：false 时 AcmBrain 回退旧 {@link AcmM39}。 */
	public static boolean ENABLED = true;

	public double windowMinDeg = 80.0;
	public double windowMaxDeg = 100.0;
	public double wideMinDeg = 75.0;
	public double wideMaxDeg = 105.0;
	public long holdTicks = 60L;
	public long cycleTicks = 120L;
	public int aimUpdateTicks = 4;
	public long sideLockTicks = 40L;
	public double altBand = 40.0;
	public double fpaDeg = 5.0;
	public double enterRange = 1200.0;
	/** 8 s × 20 tick。 */
	public double enterTtgTicks = 160.0;
	public long decoyGap = 10L;
	public int decoyBurst = 4;
	public long decoyRoundCool = 80L;
	public long decoyTurnWait = 40L;
	public double floorAgl = AcmDefense.BEAM_AGL;
	/** 合同单位格/拍；对应能量模型 vStall=18 格/秒。稿「&lt;80 格/秒」超出 FOX3 vMax。 */
	public double vStallPerTick = 18.0 / 20.0;

	public static boolean enabled() {
		return ENABLED;
	}
}
