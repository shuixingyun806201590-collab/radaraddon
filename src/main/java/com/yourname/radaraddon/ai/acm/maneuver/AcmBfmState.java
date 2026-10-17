package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 近距格斗机动的滞回状态。顶层类，勿写内部类型。
 */
public final class AcmBfmState {

	/** 当前机动（AcmBfm 常量，0 = 未定）。 */
	public int mode;
	/** 进入当前机动的拍。 */
	public long since;
	/** 候选机动与已连续出现的次数。 */
	public int pending;
	public int pendingCount;
	/** 累计切换次数（测量用）。 */
	public int switches;
	/** 剪刀/急转当前侧。 */
	public int side = 1;
	/** 战术安全退出：下一拍滞回允许立刻离开当前牌。 */
	public boolean forceLeave;

	public long age(long tick) {
		return tick - since;
	}
}
