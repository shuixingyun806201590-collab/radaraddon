package com.yourname.radaraddon.vehicle.arrest;

/**
 * 钩臂动力学（物理线程，纯 Java，顶层类）。放下：弹簧阻尼把臂压向最大下垂角（真实尾钩的下压作动筒 + 阻尼器）；收起：液压匀速收回。
 * 甲板挡住时臂角夹在"钩尖贴甲板"的角，往甲板里转的角速度按 {@link ArrestTuning#HOOK_RESTITUTION} 反弹——硬着舰钩会弹起，
 * 弹起时越过钢索就钩不住（hook skip）。
 */
public final class TailhookArm {
	private double theta, omega;
	private double prevContact = Double.NaN;

	public double theta() { return theta; }
	public double omega() { return omega; }

	/**
	 * 钩住且钢索有张力时：钩臂是铰接的二力杆，被钢索拉到与合力同一直线（真实拦阻时钩杆被拽起、钢索在钩处离开甲板），
	 * 臂角直接取该方向（再夹在 0..最大角、不低于甲板）。
	 */
	public void pin(double angle, double contact) {
		double max = Math.toRadians(ArrestTuning.HOOK_MAX_DEG);
		double a = Math.max(0.0, Math.min(max, angle));
		if (Double.isFinite(contact)) a = Math.min(a, contact);
		theta = a;
		omega = 0;
		prevContact = Double.isFinite(contact) ? contact : Double.NaN;
	}

	/**
	 * @param down    放下指令
	 * @param contact 钩尖贴甲板的臂角（{@link TailhookGeom#contactAngle}；附近没有甲板面 = +∞ 或 NaN）
	 */
	public void step(boolean down, double dt, double contact) {
		double max = Math.toRadians(ArrestTuning.HOOK_MAX_DEG);
		if (down) {
			double w = ArrestTuning.HOOK_OMEGA;
			omega += (w * w * (max - theta) - 2.0 * ArrestTuning.HOOK_ZETA * w * omega) * dt;
			theta += omega * dt;
		} else {
			omega = -ArrestTuning.HOOK_RETRACT_RATE;
			theta += omega * dt;
		}
		if (theta <= 0) {
			theta = 0;
			if (omega < 0) omega = 0;
		}
		if (theta >= max) {
			theta = max;
			if (omega > 0) omega = 0;
		}
		boolean deck = Double.isFinite(contact);
		if (deck && theta > contact) {
			// 甲板把钩头往上顶：甲板"压上来"的角速度 + 钩头撞进甲板那部分按回弹系数弹回
			double deckRate = Double.isFinite(prevContact) && dt > 0 ? (contact - prevContact) / dt : 0.0;
			double rel = omega - deckRate;
			theta = contact;
			if (rel > 0) omega = deckRate - ArrestTuning.HOOK_RESTITUTION * rel;
		}
		prevContact = deck ? contact : Double.NaN;
	}
}
