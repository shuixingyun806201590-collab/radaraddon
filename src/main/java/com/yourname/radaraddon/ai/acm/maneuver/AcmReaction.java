package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 反应延迟：新决定要连续保持 delayTicks 拍才生效（期间仍执行旧决定）；来回摇摆的决定不会生效。
 * 另提供按拍确定性的瞄准误差噪声。顶层类，勿写内部类型。
 */
public final class AcmReaction {

	private static final int NONE = Integer.MIN_VALUE;

	private int delayTicks;
	private int current = NONE;
	private int pending = NONE;
	private long pendingSince;

	public AcmReaction(int delayTicks) {
		this.delayTicks = delayTicks < 0 ? 0 : delayTicks;
	}

	public int delay() {
		return delayTicks;
	}

	public void setDelay(int delayTicks) {
		this.delayTicks = delayTicks < 0 ? 0 : delayTicks;
	}

	public int current() {
		return current;
	}

	/** 第一次调用立即采纳；之后的新决定排队 delayTicks 拍。 */
	public int filter(long tick, int decision) {
		if (current == NONE) {
			current = decision;
			pending = NONE;
			return current;
		}
		if (decision == current) {
			pending = NONE;
			return current;
		}
		if (pending != decision) {
			pending = decision;
			pendingSince = tick;
		}
		if (tick - pendingSince >= delayTicks) {
			current = pending;
			pending = NONE;
		}
		return current;
	}

	/** 立即采纳（不经延迟），比如重新开局。 */
	public void reset(int decision) {
		current = decision;
		pending = NONE;
	}

	/**
	 * 平滑的确定性瞄准误差：每 10 拍一个随机偏航/俯仰偏移（±errDeg），中间线性插值。
	 */
	public static AcmVec aimError(AcmVec dir, long seed, long tick, double errDeg) {
		if (!(errDeg > 0.0)) {
			return dir;
		}
		long k = Math.floorDiv(tick, 10L);
		double f = (tick - k * 10L) / 10.0;
		double yaw0 = (AcmPersona.unit(seed ^ 0x51ED27L, k) * 2.0 - 1.0) * errDeg;
		double yaw1 = (AcmPersona.unit(seed ^ 0x51ED27L, k + 1) * 2.0 - 1.0) * errDeg;
		double pit0 = (AcmPersona.unit(seed ^ 0x7A11L, k) * 2.0 - 1.0) * errDeg * 0.5;
		double pit1 = (AcmPersona.unit(seed ^ 0x7A11L, k + 1) * 2.0 - 1.0) * errDeg * 0.5;
		double yaw = yaw0 + (yaw1 - yaw0) * f;
		double pit = pit0 + (pit1 - pit0) * f;
		AcmVec d = dir.norm(AcmVec.NORTH);
		AcmVec r = d.rotateY(yaw);
		AcmVec right = r.cross(AcmVec.UP);
		if (right.lengthSq() > 1.0e-8) {
			r = r.rotateAxis(right.norm(), pit);
		}
		return r.norm(d);
	}
}
