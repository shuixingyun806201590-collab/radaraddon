package com.yourname.radaraddon.torpedo;

/**
 * PL004-W2 空投鱼雷的纯规则：判"空中"、干/湿段、鱼雷专用保险、直航段、寿命。
 * 不引用 Minecraft 类；世界查询在 {@link TorpedoOps}，每拍状态在 {@link TorpedoFlight}。
 * 数值门限都在 {@link TorpedoDropEnvelope}。
 */
public final class TorpedoAirborne {
	/** 空投雷标记；只有它为真时 TorpedoFlight 走空投分支、detonate 走鱼雷专用门。 */
	public static final String NBT_AIR = "radar_torp_air";
	/** 投放高度（世界 Y）。 */
	public static final String NBT_DROP_Y = "radar_torp_dropY";
	/** 投放速率（最终初速大小，格/拍）。 */
	public static final String NBT_DROP_V = "radar_torp_dropV";
	/** 正常入水那一拍的 time；存在 = 已入水（湿段）。 */
	public static final String NBT_WET_TICK = "radar_torp_wetTick";
	/** 上一拍是否在水里（判干→湿边沿）。 */
	public static final String NBT_WAS_WET = "radar_torp_wasWet";
	/** 上一个干段拍的速度（入水判定用，避开已乘水阻的速度）。 */
	public static final String NBT_DRY_VX = "radar_torp_dryVx";
	public static final String NBT_DRY_VY = "radar_torp_dryVy";
	public static final String NBT_DRY_VZ = "radar_torp_dryVz";
	/** 已跳弹次数。 */
	public static final String NBT_SKIPS = "radar_torp_skips";

	/** 载机船体底面比下方水面高这么多才算空中。 */
	public static final double AIR_GAP = 2.0;
	/** 从船体底面向下找水的最大格数。 */
	public static final int WATER_SCAN_DOWN = 64;

	private TorpedoAirborne() {}

	/**
	 * 管口所在的载机是否在空中。
	 *
	 * @param hullBottomY 载机船体世界 AABB 底面；不在船上传 NaN（岸基、地面管一律不是空中）
	 * @param waterY      船体正下方的水面高度；{@link #WATER_SCAN_DOWN} 格内无水传 NaN（算空中，交给包线拒发）
	 */
	public static boolean isAirborne(double hullBottomY, double waterY) {
		if (!Double.isFinite(hullBottomY)) return false;
		if (Double.isNaN(waterY)) return true;
		return hullBottomY - waterY >= AIR_GAP;
	}

	/**
	 * 鱼雷专用保险门（不动通用的 isArmed）。非空投雷恒为开；空投雷要求已正常入水且
	 * {@code time - wetTick >= armingTicks}，干段永不解保险。
	 */
	public static boolean gateOpen(boolean air, boolean hasWetTick, int time, int wetTick, int armingTicks) {
		if (!air) return true;
		if (!hasWetTick) return false;
		return time - wetTick >= armingTicks;
	}

	/** 入水后的直航段：此期间水平直航，不读目标、不 maintainAim、不判 HIT_PAD。 */
	public static boolean straightRun(int time, int wetTick) {
		return time - wetTick < TorpedoDropEnvelope.ARM_RUN_TICKS;
	}

	/** 寿命从入水拍起算。 */
	public static boolean lifeOver(int time, int wetTick, int lifeTicks) {
		return time - wetTick >= lifeTicks;
	}

	/** 干段上限，从生成起算。 */
	public static boolean dryOver(int time) {
		return time >= TorpedoDropEnvelope.DRY_MAX_TICKS;
	}

	/** 干→湿边沿：上一拍不在水里、这一拍在水里。 */
	public static boolean entryEdge(boolean wasWet, boolean wet) {
		return wet && !wasWet;
	}
}
