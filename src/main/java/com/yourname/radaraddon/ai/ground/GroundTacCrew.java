package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTaovTurret;
import com.yourname.radaraddon.ai.ground.tac.GroundCrewPort;
import com.yourname.radaraddon.ai.ground.tac.GroundSight;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * GV-11 游戏侧乘员（{@link GroundCrewPort}），一车一份，由 {@link GroundTacUnit} 每拍 {@link #update}：
 * <ul>
 * <li>血量 = TAOV 判死线上的余量：有效质量（VS 惯性质量 {@link GroundTaovTurret#inertiaMass} 减 {@link AiCombatMass} 的伤害账）对满血质量
 * （见过的最大有效质量：战术单位在炮塔组装之后才建，组装掉的炮塔不算）{@code hp = (m/满 − 0.75) / 0.25}（0.75 = ai_manager massDeadline）；</li>
 * <li>挨打 = {@link GroundCrewHits}（ShipDamageEvent，带攻击方位置）或有效质量掉了 0.2 % 以上（方向未知，兜底）；</li>
 * <li>抢修 = TR-4 {@link TrackRowWatch#rows} 里不驱动的履带排，修好时对每排排头 {@link TrackBlockEntity#repairRowNow}（整排耐久回满、甩掉的接回）；</li>
 * <li>烟幕 = {@link GroundSmokeWorld#launch}：发射模组的烟雾弹（真烟云，挡所有人的光学视线）。</li>
 * </ul>
 * 服务端主线程。顶层类。
 */
public final class GroundTacCrew implements GroundCrewPort {
	/** TAOV ai_manager's kill line (fraction of the full-health mass). */
	public static final double MASS_DEADLINE = 0.75;
	public final long shipId;
	private ServerLevel level;
	private GroundSight sight;
	private GroundTacRules rules;
	private double x, groundY, z, topY;
	private double full = Double.NaN, mass = Double.NaN, hp = 1.0, bearing = Double.NaN;
	private long lastHit = Long.MIN_VALUE, lastEventHit = Long.MIN_VALUE;
	/** Game tick the last repair was applied (−1 = never); the campaign lifts its hold on it. */
	public long repairedAt = -1;
	public int smokes, repairs;

	public GroundTacCrew(long shipId) {
		this.shipId = shipId;
	}

	/** Once per tick before the tactician: position, health, hits. */
	public void update(ServerLevel level, GroundSight sight, GroundTacRules rules, double x, double y, double z, double heading, long now) {
		this.level = level;
		this.sight = sight;
		this.rules = rules;
		this.x = x;
		this.z = z;
		this.groundY = com.yourname.radaraddon.ai.ground.tac.GroundLos.ownGround(sight, x, y, z);   // GV-16: not a canopy / bridge over the hull
		Object ship = VsPhysics.shipById(level, shipId);
		net.minecraft.world.phys.AABB box = VsPhysics.worldBounds(ship);
		this.topY = box == null ? groundY + 2.7 : box.maxY;
		double vs = GroundTaovTurret.inertiaMass(ship);
		if (vs > 1.0 && Double.isFinite(vs)) {
			double eff = AiCombatMass.effectiveMass(shipId, vs);
			if (Double.isNaN(full) || eff > full) full = eff;
			// GV-16 (11-03 log: "ai-combat-mass ship=7 fraction=0.300 removed=30000.0", a 14 t T-72 at 0% after one turret hit, then
			// "重伤，隐蔽待机" for good): with no TAOV bar span reported a hit is a fraction of VsPhysics.mass = its 100 t default. Our own
			// full-health mass gives the bar (same deadline as the TAOV ai_manager)
			if (!AiCombatMass.spanKnown(shipId)) AiCombatMass.noteHpSpan(shipId, full * (1.0 - MASS_DEADLINE));
			boolean dropped = !Double.isNaN(mass) && eff < mass - 0.002 * full;
			mass = eff;
			hp = Math.max(0.0, Math.min(1.0, (eff / full - MASS_DEADLINE) / (1.0 - MASS_DEADLINE)));
			if (dropped && now != lastHit) {
				lastHit = now;
				bearing = Double.NaN;   // the damage event (below) gives the direction when it knows it
			}
		}
		GroundCrewHit h = GroundCrewHits.get(shipId);
		if (h != null && h.tick != lastEventHit) {
			lastEventHit = h.tick;
			if (h.tick >= lastHit) lastHit = h.tick;
			bearing = h.known ? Math.atan2(h.fromX - x, h.fromZ - z) : bearing;
		}
	}

	@Override
	public double hp() {
		return hp;
	}

	@Override
	public long lastHitTick() {
		return lastHit;
	}

	@Override
	public double hitBearing() {
		return bearing;
	}

	@Override
	public boolean canRepair() {
		return level != null && TrackRowWatch.disabled(shipId) > 0;
	}

	@Override
	public boolean smoke(double heading) {
		if (level == null || rules == null) return false;
		int n = GroundSmokeWorld.launch(level, shipId, sight, x, topY, groundY, z, heading, rules);
		if (n == 0) return false;
		smokes++;
		RadarAddonMod.LOGGER.info("[GV-11] tank ship {}: {} smoke grenade(s) toward {}°", shipId, n, Math.round(Math.toDegrees(heading)));
		return true;
	}

	@Override
	public void repaired() {
		if (level == null) return;
		int n = 0;
		for (long key : TrackRowWatch.rows(shipId)) {
			BlockEntity be = ExistingBlockEntities.get(level, BlockPos.of(key));
			if (be instanceof TrackBlockEntity t) {
				t.repairRowNow();
				n++;
			} else if (be instanceof GiantSprocketBlockEntity g && g.isMaster() && g.layout() != null
					&& VsPhysics.shipId(VsPhysics.shipAt(level, g.getBlockPos())) == shipId) {
				g.repairNow();
				n++;
			}
		}
		if (n == 0) return;
		repairs++;
		repairedAt = level.getGameTime();
		RadarAddonMod.LOGGER.info("[GV-11] tank ship {}: crew repaired {} track row(s)", shipId, n);
	}

	public String status() {
		return String.format(java.util.Locale.ROOT, "血 %d%%%s 烟 %d 修 %d", Math.round(hp * 100.0), Double.isNaN(full) ? "（质量未知）" : "", smokes, repairs);
	}
}
