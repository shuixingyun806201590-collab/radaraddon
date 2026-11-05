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
 * 玩家召唤的友方对地攻击机（PL-014 R6，用户 11-05 E1–E8）挂在 {@link GaPilot#support} 上的状态与规则。只对这类飞机生效；
 * 其他 GaPilot 的 support 为 null，行为一字不变。规划器（GaPlanner）不改，只用它已有的三个输入：
 * 巡逻中心 {@code memory.anchor}（绕召唤点盘旋）、固定目标 {@code fixed}（呼叫打击一轮）、候选目标表 {@code seen}（本类 {@link #scan}）。
 * <ul>
 * <li>自主交战：只打本网新鲜敌对标记 {@link #ENGAGE_R} 米内的敌方 AI（TAOV AI 船或战役单位），没有标记只盘旋；</li>
 * <li>永不打步行玩家；默认不打玩家载具与别人召唤的队友机（服务器开 PvP 才打非友方玩家载具）；</li>
 * <li>预算：呼叫打击 {@link #CALL_PASSES} 轮、自主 {@link #AUTO_PASSES} 轮、AGM 全程 {@link #AGM_TOTAL} 发。</li>
 * </ul>
 * 服务器线程。顶层类。
 */
public final class GaSupport {
	public static final double ENGAGE_R = 600;
	/** 呼叫打击时，标记点这么近的非友方船直接锁船，否则打点。 */
	public static final double LOCK_R = 80;
	public static final int CALL_PASSES = 3, AUTO_PASSES = 3, AGM_TOTAL = 4;
	/** 呼叫打击这么久（tick）还没打完一轮（目标没了、打不到）就作废，回盘旋。 */
	public static final long STRIKE_GIVE_UP = 90 * 20;

	public final long shipId;
	/** 召唤点（盘旋中心）。 */
	public final TacV anchor;
	/** 服务器 PvP 开关（RadioServerConfig），由电台侧每次维护时写入。 */
	public boolean pvp;
	/** 本网新鲜敌对标记（世界坐标），电台侧每秒刷新。 */
	public List<Vec3> zones = List.of();
	/** 永不当目标的船（所有队友机，含别人的），电台侧每秒刷新。 */
	public Set<Long> exclude = Set.of();

	int callPasses, autoPasses, lastPasses = -1;
	boolean striking;
	long strikeSince;
	Vec3 strikePoint;
	/** 轮末回报（电台侧取走后清空）。 */
	String report;

	public GaSupport(long shipId, Vec3 anchor) {
		this.shipId = shipId;
		this.anchor = new TacV(anchor.x, anchor.y, anchor.z);
	}

	public int callPasses() { return callPasses; }

	public int autoPasses() { return autoPasses; }

	public boolean striking() { return striking; }

	public boolean canStrike() { return callPasses < CALL_PASSES && !striking; }

	/** 呼叫与自主的轮数都用完了。 */
	public boolean spent() { return callPasses >= CALL_PASSES && autoPasses >= AUTO_PASSES; }

	/** 取走一条轮末回报（没有则 null）。 */
	public String takeReport() {
		String r = report;
		report = null;
		return r;
	}

	/** GaPilot.tick 之前：钉住盘旋中心，按全程 AGM 预算压住 AGM 库存。 */
	void before(GaPilot p, long now) {
		p.memory.anchor = anchor;
		long left = AGM_TOTAL - p.shotsAgm;
		if (left <= 0) p.agm.rounds = 0;
		else if (p.agm.rounds > left) p.agm.rounds = (int) left;
		if (striking && now - strikeSince > STRIKE_GIVE_UP) {
			striking = false;
			p.fixed = null;
			p.target = null;
			report = "呼叫打击作废：90 秒内没能完成进场（目标丢失或打不到），回到盘旋";
		}
	}

	/** GaPilot.tick 之后：数轮次（呼叫中的那一轮记呼叫，其余记自主），呼叫轮打完即清固定目标回盘旋。 */
	void after(GaPilot p) {
		int passes = p.memory.passes;
		if (lastPasses < 0) lastPasses = passes;
		while (lastPasses < passes) {
			lastPasses++;
			if (striking) {
				striking = false;
				callPasses++;
				p.fixed = null;
				p.target = null;
				report = "呼叫打击完成一轮（第 " + callPasses + "/" + CALL_PASSES + " 次），回到盘旋";
			} else {
				autoPasses++;
				if (autoPasses == AUTO_PASSES) report = "自主攻击 " + AUTO_PASSES + " 轮已用完，只响应呼叫";
			}
		}
	}

	/**
	 * 呼叫打击：打击点 {@link #LOCK_R} 内有本类会打的船就锁船，否则打点；下一轮进场。返回拒绝原因或 null。
	 */
	String callStrike(ServerLevel l, Object ship, GaPilot p, Vec3 point, long now) {
		if (point == null || !Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) return "打击点无效";
		if (striking) return "正在执行上一次呼叫";
		if (!canStrike()) return "呼叫打击次数已用完";
		Vec3 own = ship == null ? null : VsPhysics.worldPos(ship);
		if (own == null) return "队友机不在";
		GaSupport probe = new GaSupport(shipId, point);
		probe.pvp = pvp;
		probe.exclude = exclude;
		probe.striking = true;
		probe.strikePoint = point;
		List<GaTarget> near = scan(l, ship, shipId, own, probe);
		strike(p, near.isEmpty() ? GaTarget.point(point, own.distanceTo(point)) : near.get(0), point, now);
		return null;
	}

	/** 呼叫打击：下一轮进场打 {@code fixedTarget}（船或点）。 */
	void strike(GaPilot p, GaTarget fixedTarget, Vec3 point, long now) {
		striking = true;
		strikeSince = now;
		strikePoint = point;
		p.fixed = fixedTarget;
		p.target = null;
		lastPasses = p.memory.passes;
	}

	/**
	 * 一艘船能不能进候选表（纯规则，便于离线测试）。
	 *
	 * @param baseLegal  通用合法性（AiMissileTargeting.stillLegalBvr：池、干扰、IFF 友军、同队、阵营）
	 * @param aiHull     TAOV AI 船或战役单位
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

	/** 候选目标表，取代这架飞机的 GaSense.scan：呼叫中只看呼叫点附近，否则（自主轮数没用完）看本网敌对标记附近；从不收玩家。 */
	static List<GaTarget> scan(ServerLevel l, Object ship, long sid, Vec3 own, GaSupport s) {
		List<GaTarget> out = new ArrayList<>();
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null) return out;
		List<Vec3> zones;
		double radius;
		if (s.striking && s.strikePoint != null) {
			zones = List.of(s.strikePoint);
			radius = LOCK_R;
		} else if (s.autoPasses < AUTO_PASSES) {
			zones = s.zones;
			radius = ENGAGE_R;
		} else {
			return out;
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

	/** TAOV AI 船（有 AI_INFO 名）或战役单位。 */
	static boolean aiHull(ServerLevel l, Object ship, long oid) {
		String name = AiInfoName.of(ship);
		return name != null && !name.isBlank() || CampaignBodies.member(l, oid);
	}

	/** 刚生成：沿机头给一个巡航初速，免得在空中失速掉下去。 */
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
