package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 超视距接敌几何（不开火、不防御时）：偏置拦截（不迎头直冲）、抢高度、双机钳形分开、拖/重新接敌循环。
 * 目标是带不确定度的接触：瞄准外推后的预测位置，不确定度越大偏置越宽（雷达扫描覆盖误差体积，不提前把机头压死）。
 * 距离格、速度格/秒、角度度。顶层类，勿写内部类型。
 */
public final class AcmBvrTactics {

	public static final int COMMIT = 1;
	public static final int DRAG = 2;

	/** 单机偏置角、双机钳形偏置角（度）。 */
	public static double SOLO_OFFSET_DEG = 25.0;
	public static double PINCER_OFFSET_DEG = 45.0;
	/** 不确定度加宽：每格不确定度加多少度，最多加多少。 */
	public static double UNCERTAIN_DEG_PER_BLOCK = 0.02;
	public static double UNCERTAIN_MAX_EXTRA_DEG = 20.0;
	/** 雷达天线框架：偏置总角上限。 */
	public static double MAX_OFFSET_DEG = 60.0;
	/** 偏置在 [wvr, wvr+OFFSET_FADE] 内线性收拢到 0，避免擦肩而过。 */
	public static double OFFSET_FADE = 1800.0;
	/** 抢高度：比目标高多少格；最低离地；最高离地。 */
	public static double ALT_ADVANTAGE = 60.0;
	public static double MIN_AGL = 60.0;
	public static double MAX_AGL = 400.0;
	/** 拖：目标机头指我（≤ DRAG_HOT_DEG）且距离在窗内时掉头；最长拍数、拉开多少重新接敌、冷却、最多次数。 */
	public static double DRAG_HOT_DEG = 35.0;
	public static double DRAG_MIN_RANGE = 1500.0;
	public static double DRAG_MAX_RANGE = 3000.0;
	public static long DRAG_TICKS = 160L;
	public static double RECOMMIT_GAIN = 1200.0;
	public static long DRAG_COOLDOWN = 400L;
	public static int MAX_DRAGS = 2;
	/** 外推上限（秒），拦截时间上限（秒）。 */
	public static double MAX_EXTRAPOLATE_SEC = 20.0;
	public static double MAX_INTERCEPT_SEC = 30.0;

	private AcmBvrTactics() {
	}

	/** 按最后看到的时刻外推当前位置。 */
	public static AcmVec predict(AcmVec pos, AcmVec vel, long lastSeenTick, long tick) {
		double age = (tick - lastSeenTick) / AcmEnergy.TICKS_PER_SECOND;
		if (age < 0.0) {
			age = 0.0;
		}
		if (age > MAX_EXTRAPOLATE_SEC) {
			age = MAX_EXTRAPOLATE_SEC;
		}
		return pos.addScaled(vel, age);
	}

	/** 当前偏置角（度），含不确定度加宽与近距收拢。 */
	public static double offsetDeg(boolean twoShip, double uncertainty, double range, double wvrRange,
								   AcmPersona p) {
		double base = twoShip ? PINCER_OFFSET_DEG : SOLO_OFFSET_DEG;
		if (p != null) {
			base *= 1.2 - 0.4 * p.aggression;
		}
		double extra = 0.0;
		if (uncertainty > 0.0 && Double.isFinite(uncertainty)) {
			extra = uncertainty * UNCERTAIN_DEG_PER_BLOCK;
			if (extra > UNCERTAIN_MAX_EXTRA_DEG) {
				extra = UNCERTAIN_MAX_EXTRA_DEG;
			}
		}
		double fade = (range - wvrRange) / OFFSET_FADE;
		if (fade < 0.0) {
			fade = 0.0;
		}
		if (fade > 1.0) {
			fade = 1.0;
		}
		double off = (base + extra) * fade;
		return off > MAX_OFFSET_DEG ? MAX_OFFSET_DEG : off;
	}

	/**
	 * @param side     钳形/偏置侧（±1，AcmFlight 给出，双机两人相反）
	 * @param altOffset 编队高度错层（格）
	 * @param groundY  地面高度
	 */
	public static AcmSteer steer(AcmBvrState st, AcmVec own, AcmVec nose, double v, AcmVec tgtPos, AcmVec tgtVel,
								 AcmVec tgtHeading, double uncertainty, boolean hotKnown, long lastSeenTick, long tick,
								 int side, boolean twoShip, double altOffset, double groundY, double wvrRange,
								 AcmEnergy en, AcmPersona p) {
		AcmVec pred = predict(tgtPos, tgtVel, lastSeenTick, tick);
		double range = own.distance(pred);
		AcmVec los = pred.sub(own).norm(nose);
		double aggr = p == null ? 0.5 : p.aggression;
		double hisAta = tgtHeading == null ? 180.0 : AcmVec.angleDeg(tgtHeading, los.scale(-1.0));
		if (st.phase == DRAG) {
			boolean far = range > st.dragStartRange + RECOMMIT_GAIN;
			boolean timeUp = st.age(tick) >= DRAG_TICKS;
			if (far || timeUp || range < wvrRange) {
				st.phase = COMMIT;
				st.since = tick;
				st.lastDragEnd = tick;
			}
		} else {
			boolean hot = hotKnown && hisAta < DRAG_HOT_DEG;
			boolean window = range > DRAG_MIN_RANGE && range < DRAG_MAX_RANGE;
			boolean cooled = tick - st.lastDragEnd >= DRAG_COOLDOWN;
			if (hot && window && cooled && st.drags < MAX_DRAGS && aggr < 0.75) {
				st.phase = DRAG;
				st.since = tick;
				st.drags++;
				st.dragStartRange = range;
			}
		}
		double floorY = groundY + MIN_AGL;
		double ceilY = groundY + MAX_AGL;
		if (st.phase == DRAG) {
			AcmVec away = los.scale(-1.0).horizontal().norm(nose.horizontal().norm(AcmVec.NORTH)).rotateY(30.0 * side);
			double wantY = own.y - 30.0;
			if (wantY < floorY) {
				wantY = floorY;
			}
			double dy = clamp((wantY - own.y) * 0.01, -0.2, 0.3);
			return new AcmSteer(new AcmVec(away.x, dy, away.z).norm(away), en.vMax, "bvr:drag");
		}
		AcmVec ownVel = nose.scale(v);
		AcmVec ip = AcmGeometry.leadPoint(own, ownVel, pred, tgtVel, 0.0, MAX_INTERCEPT_SEC);
		AcmVec toIp = ip.sub(own).horizontal().norm(los.horizontal().norm(AcmVec.NORTH));
		double off = offsetDeg(twoShip, uncertainty, range, wvrRange, p);
		if (en.airframe == AcmEnergy.FIGHTER) {
			// Preserve closure against a fast cold target. A fixed 25-degree offset at 440 m/s
			// only gives 399 m/s along the pursuit axis and can never catch a 400 m/s target.
			double along = tgtVel.dot(toIp);
			if (along > 0.0) {
				// Keep most of the available closure; merely keeping it positive causes minutes of tail chase.
				double closure = Math.max(20.0, (v - along) * 0.85);
				double required = (along + closure) / Math.max(1.0, v);
				double closureOffset = required >= 1.0 ? 0.0 : Math.toDegrees(Math.acos(required));
				off = Math.min(off, closureOffset);
				// Smooth the onset near zero margin. The acos boundary alone toggles full-rate turns
				// on successive ticks, spending all available thrust and pinning speed near target+20.
				off *= clamp((v - along - 20.0) / 80.0, 0.0, 1.0);
			}
		}
		AcmVec h = toIp.rotateY(off * side);
		double bias = p == null ? 0.0 : p.altitudeBias;
		double wantY = pred.y + ALT_ADVANTAGE + bias + altOffset;
		if (wantY < floorY) {
			wantY = floorY;
		}
		if (wantY > ceilY) {
			wantY = ceilY;
		}
		double dy = clamp((wantY - own.y) * 0.01, -0.25, 0.35);
		return new AcmSteer(new AcmVec(h.x, dy, h.z).norm(h), en.vMax, twoShip ? "bvr:pincer" : "bvr:offset");
	}

	private static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : (v > hi ? hi : v);
	}
}
