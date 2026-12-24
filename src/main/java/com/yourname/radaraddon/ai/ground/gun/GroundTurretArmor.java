package com.yourname.radaraddon.ai.ground.gun;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.GroundCrewHits;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/**
 * GV-11 炮塔装甲代理（用户 11-02："炮塔作为机械动力结构没法像瓦尔基里结构一样被 CBC 的火炮命中"）：TAOV 结构炮塔组装后是 Create 装配体实体
 * （炮 = CBC {@code PitchOrientedContraptionEntity}，炮塔壳 = companion 的 bearing 装配体），CBC 炮弹的方块射线只认方块 / VS 船，穿过去。
 * CBC 每段飞行调 {@code onClip(start, end)}（{@code MixinAbstractCannonProjectileTurretArmor} 反射进 {@link #tryHitClip}）：
 * <ol>
 * <li>每辆 GV-3 登记的坦克（{@link GroundGunRegistry#entries}）每刻最多一次算出炮塔装配体每个方块的世界中心：装配体局部 →
 * {@code toGlobalVector}（船坞）→ {@link VsPhysics#pointToWorld}（世界），记哪些属于火炮；</li>
 * <li>线段对每块按半径 {@link #BLOCK_R} 的球求最近交点（先过整体包围盒）；本车刚出膛的弹（{@link #MUZZLE_TICKS} 刻内、离炮塔
 * {@link #MUZZLE_R} 内）不算；</li>
 * <li>命中：TAOV 血条按弹种扣（{@link AiCombatMass#onPercent}，TAOV 报的血条跨度，与 TAOV 判死同一套；大口径实心 / 穿甲
 * {@link #BIG_AP}、大口径榴弹 {@link #BIG_HE}、其他 {@link #SMALL}），{@link GroundCrewHits} 记来袭方向（乘员会打烟 / 换位 / 脱离）；
 * 模块损伤（大口径）：打中火炮 → 火炮失效 {@link #GUN_OUT} 刻，打中炮塔壳 → 座圈卡死 {@link #RING_JAM} 刻；火花 + 金属声；炮弹被装甲挡下
 * （返回 true，CBC 销毁它）；动能弹（非榴弹）与被打那块方块面的法线夹角超过 {@link #RICOCHET_BIG}（小口径 {@link #RICOCHET_SMALL}）→
 * 跳弹：只有火花和高音金属声，不扣血、不损伤（{@link #incidence}：方块的三条装配体轴换到世界，命中点离中心最远的轴为该面法线）。</li>
 * </ol>
 * 服务端主线程（CBC 在服务端 tick 里 clip）。顶层类；停服清空缓存。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundTurretArmor {
	static final double BLOCK_R = 0.75, MUZZLE_R = 9.0;
	static final int MUZZLE_TICKS = 4;
	static final double BIG_AP = 0.30, BIG_HE = 0.22, SMALL = 0.04;
	static final int GUN_OUT = 200, RING_JAM = 160;
	/** Ricochet past this obliquity from the struck face's normal: full-calibre kinetic rounds 60°, small-calibre 45°. */
	static final double RICOCHET_BIG = Math.toRadians(60.0), RICOCHET_SMALL = Math.toRadians(45.0);
	private static final Map<Long, GroundTurretArmorShape> SHAPES = new HashMap<>();
	/** Report. */
	public static long hits, gunHits, ricochets;

	private GroundTurretArmor() {
	}

	/** CBC onClip hook: true = the round struck a tank turret here and is spent. */
	public static boolean tryHitClip(Entity projectile, Vec3 a, Vec3 b) {
		if (projectile == null || !(projectile.level() instanceof ServerLevel sl) || a == null || b == null) return false;
		// A single-use plate belongs to its moving contraption, including Guard/player turrets outside this registry.
		var panel = com.yourname.radaraddon.contraption.weapon.ContraptionPanels.clip(projectile, a, b);
		if (panel != null && com.yourname.radaraddon.contraption.weapon.ContraptionPanels.consume(panel)) return true;
		if (GroundGunRegistry.entries().isEmpty()) return false;
		long now = sl.getGameTime();
		double sx0 = Math.min(a.x, b.x) - 1.0, sy0 = Math.min(a.y, b.y) - 1.0, sz0 = Math.min(a.z, b.z) - 1.0;
		double sx1 = Math.max(a.x, b.x) + 1.0, sy1 = Math.max(a.y, b.y) + 1.0, sz1 = Math.max(a.z, b.z) + 1.0;
		double bestT = Double.POSITIVE_INFINITY;
		GroundGunEntry bestE = null;
		boolean bestGun = false;
		GroundTurretArmorShape bestS = null;
		int bestI = -1;
		for (GroundGunEntry e : GroundGunRegistry.entries()) {
			if (e.level() != sl) continue;
			GroundTurretArmorShape s = shape(e, now);
			if (s == null || s.n == 0) continue;
			if (s.maxX < sx0 || s.minX > sx1 || s.maxY < sy0 || s.minY > sy1 || s.maxZ < sz0 || s.minZ > sz1) continue;
			// the tank's own round leaving the muzzle
			double cx = 0.5 * (s.minX + s.maxX), cy = 0.5 * (s.minY + s.maxY), cz = 0.5 * (s.minZ + s.maxZ);
			if (projectile.tickCount <= MUZZLE_TICKS && a.distanceToSqr(cx, cy, cz) < MUZZLE_R * MUZZLE_R) continue;
			for (int i = 0; i < s.n; i++) {
				if (!(s.part[i] instanceof AbstractContraptionEntity part) || !armorCell(part, BlockPos.of(s.local[i]))) continue;
				double t = sphereT(a, b, s.x[i], s.y[i], s.z[i], BLOCK_R);
				if (t < bestT) {
					bestT = t;
					bestE = e;
					bestGun = s.gun[i];
					bestS = s;
					bestI = i;
				}
			}
		}
		if (bestE == null) return false;
		Vec3 hit = a.add(b.subtract(a).scale(bestT));
		double cosIn = incidence(bestS, bestI, hit, b.subtract(a));
		struck(sl, bestE, projectile, hit, b.subtract(a), bestGun, cosIn, now, new Vec3(bestS.x[bestI], bestS.y[bestI], bestS.z[bestI]));
		return true;
	}

	private static void struck(ServerLevel sl, GroundGunEntry e, Entity projectile, Vec3 hit, Vec3 dir, boolean gun, double cosIn, long now,
	                           Vec3 centre) {
		long shipId = e.shipId();
		String kind = projectile.getClass().getSimpleName();
		boolean big = projectile instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
		boolean he = kind.contains("HE") || kind.contains("Shrapnel") || kind.contains("Grapeshot") || kind.contains("Mortar");
		// GV-11 ricochet: a kinetic round meeting the armour face too obliquely glances off (HE bursts on the face whatever the angle)
		double limit = big ? RICOCHET_BIG : RICOCHET_SMALL;
		if (!he && Double.isFinite(cosIn) && cosIn < Math.cos(limit)) {
			ricochets++;
			sl.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 16, 0.2, 0.2, 0.2, 0.9);
			sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, hit.x, hit.y, hit.z, 10, 0.2, 0.2, 0.2, 0.3);
			// SFX-HIT-1 card 3.2-6: ricochet event (client plays ours, or ANVIL_LAND 3.0/1.7 as fallback when switched off)
			com.yourname.radaraddon.sfx.hit.HitSfxService.report(sl, com.yourname.radaraddon.vs2.ShipAnchor.storagePoint(sl, shipId, hit),
					com.yourname.radaraddon.sfx.hit.HitSfxKind.RICOCHET,
					com.yourname.radaraddon.sfx.hit.HitSfxMaterial.STEEL, big ? com.yourname.radaraddon.sfx.hit.HitSfxCaliber.LARGE
							: com.yourname.radaraddon.sfx.hit.HitSfxCaliber.MEDIUM, com.yourname.radaraddon.sfx.hit.HitSfxEvent.ORIGIN_TURRET,
					projectile.getDeltaMovement().length(), projectile, dir, null);   // VFX-HIT-1: direction for the visuals
			RadarAddonMod.LOGGER.info("[GV-11] tank ship {}: round {} glanced off the {} at {}° from the face normal", shipId, kind, gun ? "gun" : "turret",
					Math.round(Math.toDegrees(Math.acos(Math.min(1.0, cosIn)))));
			return;
		}
		double fraction = big ? (he ? BIG_HE : BIG_AP) : SMALL;
		AiCombatMass.onPercent(sl, hit.x, hit.y, hit.z, null, shipId, fraction);
		Vec3 back = dir.lengthSqr() < 1.0e-9 ? Vec3.ZERO : dir.normalize().scale(-150.0);
		GroundCrewHits.note(shipId, now, hit.x + back.x, hit.z + back.z, back.lengthSqr() > 0.0);
        GroundCrewHits.vehicleHit(sl, shipId, com.yourname.radaraddon.combat.ShipDamageEvents.launchShipOf(projectile), now);
		String module = "";
		if (big) {
			if (gun) {
				e.gunnery().damagedUntil = Math.max(e.gunnery().damagedUntil, now + GUN_OUT);
				module = ", gun out " + GUN_OUT / 20 + " s";
				gunHits++;
			} else {
				e.mount().jamUntil = Math.max(e.mount().jamUntil, now + RING_JAM);
				module = ", ring jammed " + RING_JAM / 20 + " s";
			}
		}
		hits++;
		sl.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 24, 0.3, 0.3, 0.3, 0.6);
		sl.sendParticles(ParticleTypes.LAVA, hit.x, hit.y, hit.z, 6, 0.2, 0.2, 0.2, 0.0);
		sl.sendParticles(he ? ParticleTypes.EXPLOSION : ParticleTypes.LARGE_SMOKE, hit.x, hit.y, hit.z, he ? 2 : 6, 0.3, 0.3, 0.3, 0.02);
		if (he) {
			sl.playSound(null, BlockPos.containing(hit), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 4.0F, 0.55F);   // HE: unchanged (its burst is the sound)
		} else {
			// SFX-HIT-1 card 3.2-6 (M7): kinetic big = penetration, small = non-penetration; fallback ANVIL_LAND 4.0/0.55.
			// VFX-HIT-2 review 8.1-1: the turret blocks live in the contraption, not in any level the exit walk could read, so the
			// spall starts at the back of the struck block's armour sphere (no mark either: the client finds no block there)
			double exit = big ? com.yourname.radaraddon.sfx.hit.HitVfxMath.sphereExit(new double[]{hit.x, hit.y, hit.z},
					new double[]{centre.x, centre.y, centre.z}, new double[]{dir.x, dir.y, dir.z}, BLOCK_R) : -1;
			com.yourname.radaraddon.sfx.hit.HitSfxService.report(sl, com.yourname.radaraddon.vs2.ShipAnchor.storagePoint(sl, shipId, hit),
					big ? com.yourname.radaraddon.sfx.hit.HitSfxKind.PENETRATE
							: com.yourname.radaraddon.sfx.hit.HitSfxKind.NONPEN, com.yourname.radaraddon.sfx.hit.HitSfxMaterial.STEEL,
					big ? com.yourname.radaraddon.sfx.hit.HitSfxCaliber.LARGE : com.yourname.radaraddon.sfx.hit.HitSfxCaliber.MEDIUM,
					com.yourname.radaraddon.sfx.hit.HitSfxEvent.ORIGIN_TURRET, projectile.getDeltaMovement().length(), projectile, dir, null, exit);
		}
		RadarAddonMod.LOGGER.info("[GV-11] tank ship {}: turret hit ({}) by {} at ({}, {}, {}), TAOV bar -{}%{}", shipId, gun ? "gun" : "turret", kind,
				Math.round(hit.x), Math.round(hit.y), Math.round(hit.z), Math.round(fraction * 100.0), module);
	}

	/** World centres of the turret's contraption blocks, once per tick. */
	private static GroundTurretArmorShape shape(GroundGunEntry e, long now) {
		long sid = e.shipId();
		GroundTurretArmorShape s = SHAPES.get(sid);
		if (s != null && s.tick == now) return s;
		if (s == null) {
			s = new GroundTurretArmorShape();
			SHAPES.put(sid, s);
		}
		s.tick = now;
		s.n = 0;
		GroundTurretMount m = e.mount();
		Object ship = m.ship();
		if (ship == null) return s;
		Entity gunEntity = m.gun();
		for (AbstractContraptionEntity part : m.turretParts()) {
			if (part.getContraption() == null) continue;
			boolean isGun = part == gunEntity;
			for (BlockPos lp : part.getContraption().getBlocks().keySet()) {
				if (!armorCell(part, lp)) continue;
				Vec3 yard = part.toGlobalVector(Vec3.atCenterOf(lp), 0.0F);
				Vec3 w = VsPhysics.pointToWorld(ship, yard, false);
				if (w != null) s.add(w.x, w.y, w.z, isGun, part, lp.asLong());
			}
		}
		return s;
	}

	/** ERA uses its exact moving shape above; spent cells must not survive in this tick's cached armour proxy. */
	private static boolean armorCell(AbstractContraptionEntity part, BlockPos local) {
		if (part.isRemoved() || part.getContraption() == null || part.getContraption().disassembled) return false;
		var info = part.getContraption().getBlocks().get(local);
		return info != null && !info.state().isAir()
				&& !(info.state().getBlock() instanceof com.yourname.radaraddon.bread.block.SingleUsePanel);
	}

	/**
	 * |cos| of the angle between the round's path and the normal of the struck face: the block's three contraption axes taken to the
	 * world (contraption → shipyard → world), the face = the axis the hit point lies furthest along from the block centre. NaN = unknown.
	 */
	static double incidence(GroundTurretArmorShape s, int i, Vec3 hit, Vec3 dir) {
		if (s == null || i < 0 || !(s.part[i] instanceof AbstractContraptionEntity part) || dir.lengthSqr() < 1.0e-12) return Double.NaN;
		Object ship = null;
		for (GroundGunEntry e : GroundGunRegistry.entries()) {
			GroundTurretArmorShape t = SHAPES.get(e.shipId());
			if (t == s) {
				ship = e.mount().ship();
				break;
			}
		}
		if (ship == null) return Double.NaN;
		Vec3 c = Vec3.atCenterOf(BlockPos.of(s.local[i]));
		Vec3 w0 = VsPhysics.pointToWorld(ship, part.toGlobalVector(c, 0.0F), false);
		if (w0 == null) return Double.NaN;
		Vec3 rel = hit.subtract(w0);
		Vec3 best = null;
		double bestDot = -1.0;
		for (int k = 0; k < 3; k++) {
			Vec3 lv = c.add(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0);
			Vec3 w = VsPhysics.pointToWorld(ship, part.toGlobalVector(lv, 0.0F), false);
			if (w == null) return Double.NaN;
			Vec3 axis = w.subtract(w0);
			if (axis.lengthSqr() < 1.0e-9) return Double.NaN;
			axis = axis.normalize();
			double dt = Math.abs(rel.dot(axis));
			if (dt > bestDot) {
				bestDot = dt;
				best = axis;
			}
		}
		return best == null ? Double.NaN : Math.abs(dir.normalize().dot(best));
	}

	/** Smallest t in [0, 1] where segment a → b enters the sphere; +∞ when it misses. */
	static double sphereT(Vec3 a, Vec3 b, double cx, double cy, double cz, double r) {
		double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, l2 = dx * dx + dy * dy + dz * dz;
		double fx = a.x - cx, fy = a.y - cy, fz = a.z - cz;
		double c = fx * fx + fy * fy + fz * fz - r * r;
		if (c <= 0.0) return 0.0;
		if (l2 < 1.0e-12) return Double.POSITIVE_INFINITY;
		double bq = fx * dx + fy * dy + fz * dz;
		double disc = bq * bq - l2 * c;
		if (disc < 0.0) return Double.POSITIVE_INFINITY;
		double t = (-bq - Math.sqrt(disc)) / l2;
		return t >= 0.0 && t <= 1.0 ? t : Double.POSITIVE_INFINITY;
	}

	/** GV-12: the hull went back to TAOV's pool. */
	public static void forget(long shipId) {
		SHAPES.remove(shipId);
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		SHAPES.clear();
	}
}
