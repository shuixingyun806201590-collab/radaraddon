package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 约 20 tick 的敌机水平航向 / 本机速度环。只存合法航迹，不进 NBT。顶层类，勿写内部类型。
 */
public final class AcmMotionRing {

	public static final int SPAN = 20;
	private static final int CAP = SPAN + 1;

	public long targetId;
	private final double[] heading = new double[CAP];
	private final double[] speed = new double[CAP];
	private final long[] at = new long[CAP];
	private int count;
	private int next;

	public void reset(long id) {
		targetId = id;
		count = 0;
		next = 0;
	}

	public void push(long tick, double headingDeg, double ownSpeed) {
		heading[next] = headingDeg;
		speed[next] = ownSpeed;
		at[next] = tick;
		next = (next + 1) % CAP;
		if (count < CAP) {
			count++;
		}
	}

	public int size() {
		return count;
	}

	/** 最近约 20 tick 的水平航向变化（最短角，度）。样本不足则用已有两端。 */
	public double headingDelta() {
		if (count < 2) {
			return 0.0;
		}
		int newest = (next + CAP - 1) % CAP;
		int oldest = oldestIndex(newest);
		return AcmTactics.wrapDelta(heading[oldest], heading[newest]);
	}

	/** 近 20 tick 掉速（格/秒），正值表示减速。 */
	public double speedBleed() {
		if (count < 2) {
			return 0.0;
		}
		int newest = (next + CAP - 1) % CAP;
		int oldest = oldestIndex(newest);
		return speed[oldest] - speed[newest];
	}

	private int oldestIndex(int newest) {
		long now = at[newest];
		int oldest = newest;
		for (int k = 1; k < count; k++) {
			int i = (newest - k + CAP) % CAP;
			oldest = i;
			if (now - at[i] >= SPAN) {
				break;
			}
		}
		return oldest;
	}
}
