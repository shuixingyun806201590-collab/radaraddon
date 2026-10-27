package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;

/**
 * 一只尾钩在物理线程上的运行态（纯 Java，顶层类）：飞机的车轮 inducer 每个物理步调一次 {@link #step}；离线仿真同一份。
 * <ol>
 *   <li>钩臂贴甲板：取钩着的那根索、否则铰点所在"附近阻拦索的甲板面"，算钩尖贴甲板的臂角，推进 {@link TailhookArm}；</li>
 *   <li>已钩住：{@link ArrestLink#stepPhysics} 出力（尾钩收起 → 停住后松脱）；阻拦机判定可以脱钩、钢索从钩里掉出
 *       （RELEASE）→ 事件 CLEAR：要求收起尾钩（inducer 清 HUD 放下手柄、方块实体锁住红石放下），钩臂按液压速度收回；</li>
 *   <li>没钩住：对每根阻拦索做连续扫掠判钩（钩尖本步与上步在该甲板本地的连线跨过钢索），70 m/s 每步 1.2 m 也不漏；
 *       越过钢索没钩上、{@link ArrestTuning#BOLTER_SECONDS} 内也没钩上别的 → BOLTER（带原因）。</li>
 * </ol>
 * 事件（CATCH / TRAP / PARTED / CLEAR / ABORT_* / BOLTER_原因 …）用 {@link #pollEvent} 取一次就清。
 */
public final class TailhookRuntime {
	private final TailhookArm arm = new TailhookArm();
	private final HashMap<ArrestLink, WheelVec> prev = new HashMap<>();
	private ArrestLink engaged;
	private String pendingMiss = "";
	private double missAge = -1;
	private String event = "";
	private double tipHeight = Double.NaN;
	private WheelVec tipShip = WheelVec.ZERO;
	/** 上一步钢索合力（世界系）；钩住且有张力时钩臂顺着它（二力杆）。 */
	private WheelVec lastPull;

	public double theta() { return arm.theta(); }
	public ArrestLink engaged() { return engaged; }
	/** 钩尖离"附近阻拦索甲板面"的高 m（不在任何甲板面上 = NaN）。 */
	public double tipHeight() { return tipHeight; }
	public WheelVec tipShip() { return tipShip; }

	public String pollEvent() {
		String e = event;
		event = "";
		return e;
	}

	/**
	 * 一个物理步。
	 *
	 * @param links  在用的阻拦索（主滑轮座登记的全部；本方法自己按甲板筛）
	 * @param deckOf 阻拦索 → 本步甲板快照（陆上 = 世界恒等；船上快照没有 / 过期 / 不同维度 → null）
	 * @return 钩住时本步拦阻力，否则 null
	 */
	public ArrestOutput step(long aircraftId, TailhookSpec spec, WheelBodyState air, List<ArrestLink> links,
			Function<ArrestLink, WheelBodyState> deckOf, double dt, long nanos) {
		ArrestLink eng = engaged;
		if (eng != null && (!eng.alive() || !eng.engaged() || eng.aircraftId() != aircraftId)) eng = engaged = null;
		// 1 钩臂贴哪块甲板面
		ArrestLink rideLink = eng;
		WheelBodyState rideDeck = eng == null ? null : deckOf.apply(eng);
		WheelVec pivotW = air.toWorld(spec.pivot());
		if (eng == null) {
			for (ArrestLink l : links) {
				if (!l.alive()) continue;
				WheelBodyState d = deckOf.apply(l);
				if (d != null && l.inArea(d.toShip(pivotW))) {
					rideLink = l;
					rideDeck = d;
					break;
				}
			}
		}
		double contact = Double.POSITIVE_INFINITY;
		WheelVec aftL = null, downL = null, pivotL = null;
		if (rideDeck != null) {
			pivotL = rideDeck.toShip(pivotW);
			aftL = rideDeck.dirToShip(air.dirToWorld(spec.aft()));
			downL = rideDeck.dirToShip(air.dirToWorld(spec.down()));
			contact = TailhookGeom.contactAngle(pivotL, aftL, downL, spec.armLen(), rideLink.deckY());
		}
		boolean lowered = spec.lowered() || (eng != null && eng.phase() == ArrestPhase.RUNOUT);
		WheelVec pull = eng == null ? null : lastPull;
		if (pull != null && pull.length() > ArrestTuning.ARM_PIN_LOAD_G * ArrestTuning.G * air.mass()) {
			// 钩杆是铰接的二力杆：被钢索拉到与合力同一直线，力线过铰点（机腹），不在甲板高度——前起落架不会被压到底
			WheelVec ps = air.dirToShip(pull);
			arm.pin(Math.atan2(ps.dot(spec.down()), ps.dot(spec.aft())), contact);
		} else {
			arm.step(lowered, dt, contact);
		}
		tipShip = TailhookGeom.tip(spec.pivot(), spec.aft(), spec.down(), spec.armLen(), arm.theta());
		tipHeight = rideDeck == null ? Double.NaN
				: TailhookGeom.tip(pivotL, aftL, downL, spec.armLen(), arm.theta()).y - rideLink.deckY();
		// 2 钩住了
		if (eng != null) {
			if (!spec.lowered()) eng.hookRaised();
			ArrestOutput o = eng.stepPhysics(air, rideDeck, tipShip, dt, nanos);
			if (o != null && !o.event().isEmpty()) event = "RELEASE".equals(o.event()) ? "CLEAR" : o.event();
			lastPull = o != null && o.hasForce() ? o.force() : null;
			if (!eng.engaged()) {
				engaged = null;
				lastPull = null;
			}
			prev.clear();
			return o;
		}
		lastPull = null;
		// 3 判钩（钩子收着不判）
		if (arm.theta() < Math.toRadians(ArrestTuning.HOOK_ACTIVE_DEG)) {
			prev.clear();
			missAge = -1;
			return null;
		}
		prev.keySet().removeIf(l -> !l.alive());
		for (ArrestLink l : links) {
			if (!l.alive()) continue;
			WheelBodyState d = deckOf.apply(l);
			if (d == null) {
				prev.remove(l);
				continue;
			}
			WheelVec now = d.toShip(air.toWorld(tipShip));
			WheelVec p = prev.put(l, now);
			if (p == null) continue;
			String r = l.tryCatch(aircraftId, spec.key(), air, d, tipShip, p, now, nanos);
			if (r.isEmpty()) {
				engaged = l;
				event = "CATCH";
				pendingMiss = "";
				missAge = -1;
				prev.clear();
				return null;
			}
			if (!"NONE".equals(r)) {
				pendingMiss = r;
				missAge = 0;
			}
		}
		if (missAge >= 0) {
			missAge += dt;
			if (missAge > ArrestTuning.BOLTER_SECONDS) {
				event = "BOLTER_" + pendingMiss;
				missAge = -1;
			}
		}
		return null;
	}
}
