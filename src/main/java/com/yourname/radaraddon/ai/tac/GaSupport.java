package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 玩家召唤的友方队友机（PL-014 R6，用户 11-05）的共用大脑，挂在三种驾驶员上：对地攻击 {@link GaPilot#support}（jh17 / noxes-jdam）、
 * 战术空战 {@link TacPilot#support}（noxes-FOX2 制空）、攻击直升机 {@link HeliPilot#support}（rseji-AGM，AGM + 机枪）。
 * 其他飞机的 support 为 null，行为一字不变。三套规划器都不改，只换输入：巡逻中心 {@code memory.anchor}（{@link SupportOrbit}）、
 * 候选目标（本类 {@link #scan} / {@link #tacTarget}）、对地机的固定目标 {@code fixed}。
 * <ul>
 * <li>电台库存机携带有限弹药，沿用其他来源的原有补弹规则；油量（时间）受限，到时 {@link #rtb} 飞向远处离场点，飞远即由电台侧删船；</li>
 * <li>自主交战：对地 / 直升机只打本网新鲜敌对标记 {@link #ENGAGE_R} 米内的敌方 AI 地面目标；制空只打盘旋中心或敌对标记
 *     {@link #AIR_R} 米内的敌方 AI 飞机；没有就只盘旋；</li>
 * <li>永不打步行玩家；默认不打玩家载具与任何队友机（服务器 PvP 开关放开）；</li>
 * <li>呼叫：对地机下一轮进场打呼叫点（{@link #LOCK_R} 内有船锁船，否则打点），打完一轮回盘旋；制空 / 直升机飞到呼叫点盘旋交战，
 *     开火后 {@link #ENGAGE_HOLD} 秒或到点 {@link #IDLE_HOLD} 秒没目标即完成；{@link #CALL_GIVE_UP} 秒没完成作废。</li>
 * <li>指定进入方向（RW-3，地图 12 点钟盘）：先沿目标外的圆弧绕到那一侧的就位点（{@link SupportOrbit#setupWaypoint}），就位期间不取目标；
 *     到了那一侧（方位差 ≤ 25°、在就位圆 0.9 倍外，机头朝哪都行；RW-3b）就放出目标，规划器自己转向直线进场 / 直升机按当时方位定 AGM 站位，
 *     于是从那一侧打；
 *     {@link SupportOrbit#SETUP_GIVE_UP} 秒没就位就照常打；对地机没打出弹的一轮会再回那一侧重进。</li>
 * </ul>
 * 服务器线程。顶层类。
 */
public final class GaSupport {
	public static final int GA = 0, TAC = 1, HELI = 2;
	public static final double ENGAGE_R = 600, AIR_R = 3000, LOCK_R = 80, ARRIVE_R = 600;
	/** 秒。 */
	public static final double ENGAGE_HOLD = 30, IDLE_HOLD = 60, CALL_GIVE_UP = 120;

	public final long shipId;
	public final int driver;
	/** 召唤点（盘旋中心）。 */
	public final TacV anchor;
	public transient TacV regionAnchor;
	public transient boolean passengers;
	/** 服务器 PvP 开关（RadioServerConfig），电台侧每秒写入。 */
	public boolean pvp;
	/** 本网新鲜敌对标记（世界坐标），电台侧每秒刷新。 */
	public List<Vec3> zones = List.of();
	/** 永不当目标的船（所有队友机，含别人的），电台侧每秒刷新。 */
	public Set<Long> exclude = Set.of();

	int calls, lastPasses = -1;
	boolean striking;
	long strikeSince, firstShotAt = -1, arrivedAt = -1, shotsAtCall;
	Vec3 strikePoint;
	// Inventory-backed radio flights have one magazine per sortie. No other pilot changes mode.
	private boolean baseStores, empty;
	static final int ROCKETS = 2 * 14, GUN_ROUNDS = 300; // two standard pods and one gun belt
	private TacV home;
	public void useBaseStores(Vec3 pad) {
		baseStores = true;
		if (driver != HELI && pad != null) home = TacSense.v(pad);
	}
	boolean limited() { return baseStores; }
	public boolean outOfAmmo() { return baseStores && empty; }
	static int gunLeft(GaSupport support, long used) {
		return support != null && support.limited() ? (int)Math.max(0, GUN_ROUNDS - used) : Integer.MAX_VALUE;
	}

	boolean rtb;
	long rtbSince;
	TacV egress;
	/** 轮末 / 呼叫完成 / 返航回报（电台侧取走后清空）。 */
	String report;
	/** 进入方向（钟点 1..12，0 = 不指定）；setup = 正在往那一侧就位；heldFixed = 就位前先收着的对地机固定目标。 */
	int ingressHour, pendingHour;
	boolean setup;
	long setupSince, lastNow;
	/** 本机上一 tick 的位置（就位绕行的航路点按它算）。 */
	TacV lastPos;
	GaTarget heldFixed;

	/** 探针：累计开火数（导弹、火箭、炸弹、炮弹）、出现过目标、当前与盘旋中心的水平距离、当前模式名、当前目标。 */
	public long shots;
	public boolean hadTarget;
	public double centreDist = -1;
	public String mode = "", targetLabel = "";

	public GaSupport(long shipId, Vec3 anchor) {
		this(shipId, GA, anchor);
	}

	public GaSupport(long shipId, int driver, Vec3 anchor) {
		this.shipId = shipId;
		this.driver = driver;
		this.anchor = new TacV(anchor.x, anchor.y, anchor.z);
	}

	public int calls() { return calls; }

	public boolean striking() { return striking; }

	public boolean returning() { return rtb; }

	public boolean canStrike() { return !striking && !rtb && !outOfAmmo(); }

	/** 本次呼叫指定的进入钟点（0 = 不指定）。 */
	public int ingressHour() { return ingressHour; }

	/** 正在往进入方向那一侧就位。 */
	public boolean settingUp() { return setup; }

	/** 下一次呼叫的进入钟点（电台侧在呼叫前设；1..12 有效，其它 = 不指定）。 */
	public void nextIngress(int hour) {
		pendingHour = SupportOrbit.validHour(hour) ? hour : 0;
	}

	/** 取走一条回报（没有则 null）。 */
	public String takeReport() {
		String r = report;
		report = null;
		return r;
	}

	/** 本 tick 的巡逻中心（制空 / 直升机呼叫时飞到呼叫点；返航时是离场点）。 */
	public TacV centre() {
		if (setup && striking && !rtb && strikePoint != null) return SupportOrbit.setupWaypoint(TacSense.v(strikePoint), lastPos, ingressHour, setupDist());
		return SupportOrbit.centre(regionAnchor != null && canStrike() ? regionAnchor : anchor, rtb, egress, striking, driver != GA, strikePoint == null ? null : TacSense.v(strikePoint));
	}

	double setupDist() {
		return driver == HELI ? SupportOrbit.SETUP_HELI : driver == TAC ? SupportOrbit.SETUP_FIGHTER : SupportOrbit.SETUP_JET;
	}

	/** 就位检查（每 tick，在交给规划器前）：到了那一侧或就位超时就结束就位，放出目标、重置呼叫作废计时。返回是否刚结束。 */
	boolean setupTick(TacV pos, long now) {
		lastNow = now;
		if (pos != null) lastPos = pos;
		if (!setup) return false;
		if (!striking || rtb || strikePoint == null) {
			setup = false;
			return false;
		}
		boolean there = SupportOrbit.onSide(TacSense.v(strikePoint), pos, ingressHour, setupDist());
		boolean late = now - setupSince > SupportOrbit.SETUP_GIVE_UP * 20;
		if (!there && !late) return false;
		setup = false;
		strikeSince = now;
		report = there ? "已到 " + ingressHour + " 点方向，进入攻击" : "没能绕到 " + ingressHour + " 点方向，按现在的位置进入攻击";
		return true;
	}

	/** 油尽：飞向离场点，不再交战（"燃油耗尽"提示由电台侧 AirSupportFuel 发，这里不另报）。 */
	public void rtb(Vec3 pos, long now) {
		if (rtb) return;
		rtb = true;
		rtbSince = now;
		striking = false;
		// Fixed wings leave the active scene toward their airfield. Helicopters keep their own approach.
		egress = SupportOrbit.egress(anchor, home != null ? home : pos == null ? anchor : TacSense.v(pos));
		setup = false;
		heldFixed = null;
	}

	/** 返航完成（电台侧据此删船）。 */
	public boolean gone(Vec3 pos, long now) {
		return rtb && pos != null && SupportOrbit.gone(anchor, TacSense.v(pos), (now - rtbSince) / 20.0);
	}

	// ------------------------------------------------------------------ calls

	/** 对地机呼叫：打击点 {@link #LOCK_R} 内有本类会打的船就锁船，否则打点；下一轮进场。返回拒绝原因或 null。 */
	String callStrike(ServerLevel l, Object ship, GaPilot p, Vec3 point, long now) {
		String no = callRefusal(point);
		if (no != null) return no;
		Vec3 own = ship == null ? null : VsPhysics.worldPos(ship);
		if (own == null) return "队友机不在";
		GaSupport probe = new GaSupport(shipId, GA, point);
		probe.pvp = pvp;
		probe.exclude = exclude;
		probe.striking = true;
		probe.strikePoint = point;
		List<GaTarget> near = scan(l, ship, shipId, own, probe);
		startCall(point, now);
		GaTarget fixed = near.isEmpty() ? GaTarget.point(point, own.distanceTo(point)) : near.get(0);
		if (setup) {
			heldFixed = fixed;
			p.fixed = null;
		} else {
			p.fixed = fixed;
		}
		p.target = null;
		lastPasses = p.memory.passes;
		return null;
	}

	/** 制空 / 直升机呼叫：飞到呼叫点交战。 */
	String callStation(Vec3 point, long now) {
		String no = callRefusal(point);
		if (no != null) return no;
		startCall(point, now);
		return null;
	}

	private String callRefusal(Vec3 point) {
		if (point == null || !Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) return "打击点无效";
		if (rtb) return "队友机油量见底，正在返航";
		if (striking) return "正在执行上一次呼叫";
		return null;
	}

	private void startCall(Vec3 point, long now) {
		striking = true;
		strikeSince = now;
		strikePoint = point;
		firstShotAt = -1;
		arrivedAt = -1;
		shotsAtCall = shots;
		ingressHour = pendingHour;
		pendingHour = 0;
		setup = SupportOrbit.validHour(ingressHour);
		setupSince = now;
		heldFixed = null;
	}

	private void endCall(String why) {
		striking = false;
		setup = false;
		heldFixed = null;
		calls++;
		report = why;
	}

	/** 制空 / 直升机呼叫进度：开火后坚持 {@link #ENGAGE_HOLD} 秒、或到点 {@link #IDLE_HOLD} 秒没开火，即完成。 */
	void stationProgress(TacV pos, long now) {
		if (!striking || strikePoint == null) return;
		if (shots > shotsAtCall && firstShotAt < 0) firstShotAt = now;
		if (arrivedAt < 0 && pos != null && pos.sub(TacSense.v(strikePoint)).flat().len() <= ARRIVE_R) arrivedAt = now;
		if (firstShotAt >= 0 && now - firstShotAt >= ENGAGE_HOLD * 20)
			endCall("呼叫点交战完成（第 " + (calls + 1) + " 次呼叫），回到盘旋");
		else if (arrivedAt >= 0 && firstShotAt < 0 && now - arrivedAt >= IDLE_HOLD * 20)
			endCall("到达呼叫点 " + Math.round(IDLE_HOLD) + " 秒没发现敌方目标，回到盘旋");
	}

	private boolean callTimedOut(long now) {
		if (!striking || setup || now - strikeSince <= CALL_GIVE_UP * 20) return false;
		striking = false;
		heldFixed = null;
		report = "呼叫作废：" + Math.round(CALL_GIVE_UP) + " 秒内没能完成（目标丢失或打不到），回到盘旋";
		return true;
	}

	// ------------------------------------------------------------------ per-driver hooks

	/** 对地机 tick 前：盘旋中心、弹药检查、呼叫超时 / 返航时清固定目标。 */
	void before(GaPilot p, long now) {
		if (setupTick(p.last == null ? null : p.last.pos, now) && heldFixed != null) {
			p.fixed = heldFixed;
			p.target = null;
			heldFixed = null;
		}
		p.memory.anchor = centre();
		if (!baseStores) p.agm.rounds = GaAgmStock.ROUNDS;
		if (callTimedOut(now) || rtb) {
			if (p.fixed != null) {
				p.fixed = null;
				p.target = null;
			}
		}
	}

	/**
	 * 对地机 tick 后：呼叫后打出过弹的一轮结束（passes 增加）即完成呼叫回盘旋；一发没打的一轮（目标在正下方、错过投放窗口等，
	 * 规划器自己结束了这一轮）不算，固定目标留着再进一轮，{@link #CALL_GIVE_UP} 秒兜底。探针。
	 */
	void after(GaPilot p) {
		if (baseStores) empty = p.jdam ? p.jdamShots > 0 : p.cbu ? p.bombsLeft == 0
				: p.agm.rounds == 0 && p.rockets >= ROCKETS && gunLeft(this, p.gunRounds) == 0;
		shots = p.shotsAgm + p.rockets + p.gunRounds + p.jdamShots + p.bombShots + p.heavyShots;
		int passes = p.memory.passes;
		if (lastPasses < 0) lastPasses = passes;
		while (lastPasses < passes) {
			lastPasses++;
			if (striking && shots > shotsAtCall) {
				p.fixed = null;
				p.target = null;
				endCall("呼叫打击完成一轮（第 " + (calls + 1) + " 次呼叫），回到盘旋");
			} else if (striking && SupportOrbit.validHour(ingressHour) && p.fixed != null) {
				// 指定了方向：没打出去的一轮回到那一侧重进，不在原地兜圈换了方向
				heldFixed = p.fixed;
				p.fixed = null;
				p.target = null;
				setup = true;
				setupSince = lastNow;
				report = "呼叫目标这一轮没打出去（" + p.passWhy() + "），回 " + ingressHour + " 点方向重进";
			} else if (striking) report = "呼叫目标这一轮没打出去（" + p.passWhy() + "），再进一轮";
		}
		probe(p.target != null, p.target == null ? "" : p.target.label(), p.lastCmd == null ? "" : p.lastCmd.mode.label,
				p.last == null ? null : p.last.pos);
	}

	/** 制空机 tick 前：盘旋中心、弹药检查。 */
	void beforeTac(TacPilot p, long now) {
		setupTick(p.last == null ? null : p.last.pos, now);
		p.memory.anchor = centre();
		if (!baseStores) {
			p.far = TacPilot.FAR_ROUNDS;
			p.close = TacPilot.CLOSE_ROUNDS;
		}
		callTimedOut(now);
	}

	void afterTac(TacPilot p, long now) {
		if (baseStores) empty = p.far == 0 && p.close == 0 && gunLeft(this, p.gunRounds) == 0;
		shots = p.shotsFar + p.shotsClose + p.gunRounds;
		TacV pos = p.last == null ? null : p.last.pos;
		stationProgress(pos, now);
		probe(p.targetId != 0, p.targetId == 0 ? "" : "船" + p.targetId, p.lastCmd == null ? "" : p.lastCmd.mode.label, pos);
	}

	/** 直升机 tick 前：仅维护盘旋中心与呼叫时限。 */
	void beforeHeli(HeliPilot p, long now) {
		setupTick(p.body == null ? null : p.body.pos, now);
		p.memory.anchor = centre();
		callTimedOut(now);
	}

	void afterHeli(HeliPilot p, long now) {
		if (baseStores && !p.transport()) empty = p.stores.initialized && p.stores.gun == 0
				&& p.stores.rounds(HeliPlanner.KIND_AGM) == 0;
		shots = p.shotsAgm + p.shotsAam + p.gunRounds + p.rockets;
		TacV pos = p.body == null ? null : p.body.pos;
		stationProgress(pos, now);
		probe(p.target != null, p.target == null ? "" : p.target.label(), p.lastCmd == null ? "" : p.lastCmd.mode.label, pos);
	}

	private void probe(boolean target, String label, String modeLabel, TacV pos) {
		hadTarget |= target;
		targetLabel = label == null ? "" : label;
		mode = modeLabel == null ? "" : modeLabel;
		if (pos != null) centreDist = pos.sub(centre()).flat().len();
	}

	// ------------------------------------------------------------------ targets

	/**
	 * 一艘船能不能进候选表（纯规则，便于离线测试）。
	 *
	 * @param baseLegal   通用合法性（AiMissileTargeting.stillLegalBvr：池、干扰、IFF 友军、同队、阵营）
	 * @param aiHull      TAOV AI 船或战役单位
	 * @param supportHull 别人或自己召唤的队友机
	 */
	public static boolean candidate(boolean baseLegal, boolean aiHull, boolean supportHull, boolean pvp,
									Vec3 at, List<Vec3> zones, double radius) {
		if (!baseLegal || at == null) return false;
		if (supportHull && !pvp) return false;
		if (!aiHull && !pvp) return false;
		return near(at, zones, radius);
	}

	static boolean near(Vec3 at, List<Vec3> zones, double radius) {
		if (zones == null) return false;
		double r2 = radius * radius;
		for (Vec3 z : zones) {
			if (z == null) continue;
			double dx = at.x - z.x, dz = at.z - z.z;
			if (dx * dx + dz * dz <= r2) return true;
		}
		return false;
	}

	/** 地面候选（对地机、直升机），取代这架飞机的 GaSense.scan；从不收玩家；返航时为空。 */
	static List<GaTarget> scan(ServerLevel l, Object ship, long sid, Vec3 own, GaSupport s) {
		List<GaTarget> out = new ArrayList<>();
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null || s.rtb || s.setup) return out;
		List<Vec3> zones;
		double radius;
		if (s.striking && s.strikePoint != null) {
			zones = List.of(s.strikePoint);
			radius = s.driver == GA ? LOCK_R : ENGAGE_R;
		} else {
			zones = s.zones;
			radius = ENGAGE_R;
		}
		if (zones.isEmpty()) return out;
		for (Object other : VS2ReflectionHelper.getAllShips(l)) {
			long oid = VS2ReflectionHelper.getShipId(other);
			if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
			AABB box = VS2ReflectionHelper.getShipyardAABB(other);
			if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < GaSense.MIN_SPAN) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > GaSense.SCAN || op.y - TacSense.ground(l, op.x, op.z) > GaSense.GROUND_AGL) continue;
			if (!near(op, zones, radius)) continue;
			boolean base = AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, GaSense.MIN_RANGE, GaSense.SCAN);
			if (!candidate(base, aiHull(l, other, oid), s.exclude.contains(oid), s.pvp, op, zones, radius)) continue;
			out.add(new GaTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d));
		}
		out.sort(Comparator.comparingDouble(g -> g.dist));
		return out;
	}

	/**
	 * 制空目标，取代这架飞机的 TacSense.target：只收飞着的敌方 AI 飞机，在盘旋中心（呼叫中 = 呼叫点）或任一敌对标记 {@link #AIR_R} 内；
	 * 返航时没有。填 {@code p} 的目标字段，返回船号（0 = 无）。
	 */
	static long tacTarget(ServerLevel l, Object ship, long sid, long current, TacPicture p, GaSupport s) {
		BlockPos brain = TacSense.brainPos(ship);
		long id = 0L;
		if (!s.rtb && !s.setup && brain != null) {
			TacV c = s.centre();
			List<Vec3> zones = new ArrayList<>();
			zones.add(new Vec3(c.x, c.y, c.z));
			if (!s.striking) zones.addAll(s.zones);
			double best = Double.MAX_VALUE;
			for (Object other : VS2ReflectionHelper.getAllShips(l)) {
				long oid = VS2ReflectionHelper.getShipId(other);
				if (oid == sid || oid <= 0L || !VS2ReflectionHelper.isShipInDimension(other, l)) continue;
				AABB box = VS2ReflectionHelper.getShipyardAABB(other);
				if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < TacSense.MIN_SPAN) continue;
				Vec3 op = VsPhysics.worldPos(other);
				if (op == null || op.y - TacSense.ground(l, op.x, op.z) <= TacSense.AIR_AGL) continue;
				if (!near(op, zones, AIR_R)) continue;
				double d = op.distanceToSqr(p.pos.x, p.pos.y, p.pos.z);
				if (oid != current && d >= best) continue;
				if (!candidate(TacSense.legal(l, brain, sid, oid), aiHull(l, other, oid), s.exclude.contains(oid), s.pvp, op, zones, AIR_R)) continue;
				if (oid == current) { id = oid; break; }
				best = d;
				id = oid;
			}
		}
		Object t = id == 0L ? null : VsPhysics.shipById(l, id);
		Vec3 tp = t == null ? null : VsPhysics.worldPos(t);
		if (tp == null) {
			p.hasTarget = false;
			return 0L;
		}
		p.hasTarget = true;
		p.bodyGap = TacSense.radius(ship) + TacSense.radius(t);
		p.tpos = TacSense.v(tp);
		p.tvel = TacSense.v(VsPhysics.pointVelocity(t, tp));
		p.targetAir = true;
		return id;
	}

	/** TAOV AI 船（有 AI_INFO 名）或战役单位。 */
	static boolean aiHull(ServerLevel l, Object ship, long oid) {
		String name = AiInfoName.of(ship);
		return name != null && !name.isBlank() || CampaignBodies.member(l, oid);
	}

	/** 刚生成：沿机头给一个巡航初速，免得在空中失速掉下去（直升机不用：它由运动学模型摆位）。 */
	static boolean kick(ServerLevel l, Object ship, double speed) {
		TacPicture tp = new TacPicture();
		if (!TacSense.own(l, ship, tp)) return false;
		TacV n = tp.nose.flat().len() > 0.1 ? tp.nose.flat().unit() : new TacV(0, 0, 1);
		Vec3 want = new Vec3(n.x * speed, 0, n.z * speed);
		Vec3 have = VsPhysics.pointVelocity(ship, VsPhysics.worldPos(ship));
		VsPhysics.wake(ship);
		return VsPhysics.applyDeltaV(ship, want.subtract(have == null ? Vec3.ZERO : have));
	}
}
