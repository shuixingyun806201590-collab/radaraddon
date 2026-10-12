package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;

import javax.annotation.Nullable;

/**
 * 对地/对舰 HE：走 CBC {@link ShellExplosion}，让 TAOV 0.7 的
 * {@code MixinExplosion} + {@code WorldWithExplosionQuery} 按船坞实心方块和装甲重算破坏。
 * <p>
 * GPS / 卫星 / 坐标制导在世界坐标爆炸，原点往往在水里或空中，旁边船体吃不到。
 * {@link #splashNearbyShips} 在近处船体最近点再补一次世界坐标 HE（不在船坞 destroyBlock）。
 */
public final class TaovHeBlast {
	/** TAOV Hellfire JSON 下限约 10；AGM 略强于机载反坦克弹。 */
	public static final float AGM1_POWER = 12.0F;
	public static final float AGM2_POWER = 14.0F;
	/** 垂发战斗部大于 AGM。 */
	public static final float VLS_POWER = 22.0F;
	/** 巨炮 HE：大于垂发，低于钻地弹。 */
	public static final float NAVAL_HE_POWER = 30.0F;
	/** 垂发防空弹头：弱于高爆垂发，略低于集束航弹。 */
	public static final float VLS_SAM_POWER = 8.0F;
	/** 钻地弹：大于垂发。 */
	public static final float PENETRATOR_POWER = 32.0F;
	/** 鱼雷水下接触炸，略强于 AGM-2。 */
	public static final float TORPEDO_POWER = 18.0F;
	/**
	 * 航弹 HE 阶梯（钻地弹 {@link #PENETRATOR_POWER}=32 不动）：
	 * JDAM-2 &gt; JDAM-1 &gt; 重航弹 &gt; 高阻 &gt; 集束 &gt; 中航弹 &gt; 小航弹。
	 */
	public static final float JDAM2_POWER = 26.0F;
	public static final float JDAM1_POWER = 22.0F;
	/** 兼容旧名：JDAM-1 / 混装挂架 */
	public static final float JDAM_POWER = JDAM1_POWER;
	public static final float HEAVY_BOMB_POWER = 18.0F;
	public static final float HIGHRES_POWER = 14.0F;
	public static final float CLUSTER_POWER = 10.0F;
	public static final float MEDIUM_BOMB_POWER = 7.0F;
	public static final float LITTLE_BOMB_POWER = 4.0F;
	public static final float MAX_SHELL_POWER = 40.0F;
	/** AI 导弹 GUI 写入实体的 HE 覆盖；玩家挂架弹药没有这个键。 */
	public static final String NBT_AI_HE = "radar_ai_he_power";
	public static final float AGM1_IMPULSE = 9.0e4F;
	public static final float AGM2_IMPULSE = 1.2e5F;
	public static final float VLS_IMPULSE = 2.2e5F;
	public static final float PENETRATOR_IMPULSE = 3.6e5F;
	/** 世界坐标补炸近船：一发不要对整港每艘都 ShellExplosion。 */
	private static final int MAX_SPLASH_SHIPS = 6;

	private TaovHeBlast() {}

	/** 按实体类走航弹阶梯；钻地弹不走这里。 */
	public static float bombHe(@Nullable Entity e) {
		if (e == null) return MEDIUM_BOMB_POWER;
		String n = e.getClass().getName().toLowerCase();
		if (n.contains("jdam2")) return JDAM2_POWER;
		if (n.contains("jdam")) return JDAM1_POWER;
		if (n.contains("highresistance")) return HIGHRES_POWER;
		if (n.contains("cluster")) return CLUSTER_POWER;
		if (n.contains("mediumbomb")) return MEDIUM_BOMB_POWER;
		if (n.contains("littlebomb")) return LITTLE_BOMB_POWER;
		if (n.contains("bombtanshe")) return HEAVY_BOMB_POWER;
		return MEDIUM_BOMB_POWER;
	}

	public static boolean isJdam(@Nullable Entity e) {
		if (e == null) return false;
		String n = e.getClass().getName().toLowerCase();
		return n.contains("jdam");
	}

	public static boolean isCluster(@Nullable Entity e) {
		return e != null && e.getClass().getName().toLowerCase().contains("cluster");
	}

	public static int craterH(float he) {
		return Mth.clamp(Math.round(he * 0.55F), 3, 16);
	}

	public static int craterV(float he) {
		return Mth.clamp(Math.round(craterH(he) * 0.78F), 3, 13);
	}

	public static float bombHurt(float he) {
		return 10.0F + he * 1.6F;
	}

	public static double bombHurtRadius(float he) {
		return 6.0 + he * 0.42;
	}

	public static void craterForHe(net.minecraft.world.level.LevelAccessor world, double x, double y, double z, float he) {
		BlastDestroyPass.crater(world, x, y, z, craterH(he), craterV(he), true);
	}

	public static float aiHePower(@Nullable Entity source, float fallback) {
		if (source == null) return fallback;
		CompoundTag nbt = source.getPersistentData();
		if (!nbt.contains(NBT_AI_HE)) return fallback;
		return Mth.clamp(nbt.getFloat(NBT_AI_HE), 4.0F, MAX_SHELL_POWER);
	}

	/** 核弹 GUI 伤害相对垂发默认 22 的倍率，0.25–2。 */
	public static float aiNukeScale(@Nullable Entity source) {
		if (source == null) return 1.0F;
		CompoundTag nbt = source.getPersistentData();
		if (!nbt.contains(NBT_AI_HE)) return 1.0F;
		return Mth.clamp(nbt.getFloat(NBT_AI_HE) / VLS_POWER, 0.25F, 2.0F);
	}

	public static void detonate(ServerLevel level, Entity source, Vec3 pos, float power) {
		explodeAt(level, source, pos, power);
	}

	/**
	 * 导弹打中 VS 碰撞盒时，爆心常在空气里。按目标船补炸船壳，并带船 id 扣 TAOV AI 血。
	 * 附近没有船时，{@code worldBlastIfNoShip} 才走原来的世界爆炸。
	 */
	public static void strike(net.minecraft.world.level.LevelAccessor world, @Nullable Entity source,
							  double x, double y, double z, float power, boolean worldBlastIfNoShip) {
		if (!(world instanceof ServerLevel level) || level.isClientSide()) return;
		if (source != null && !WeaponFxGate.isOurWeapon(source)) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		Vec3 pos = new Vec3(x, y, z);
		long shipId = resolveStrikeShip(level, source, pos, power);
		AiCombatMass.onBurst(level, x, y, z, power, source, shipId);
		if (shipId != 0L && blastHull(level, source, pos, power, shipId)) return;
		if (worldBlastIfNoShip) {
			try {
				level.explode(null, x, y, z, Math.max(2.0F, Math.min(power, MAX_SHELL_POWER)),
						Level.ExplosionInteraction.BLOCK);
			} catch (Throwable ignored) {}
		}
	}

	/**
	 * GPS/卫星等世界坐标爆炸：把爆心半径内的 VS 船按距离衰减再炸一次船体最近点。
	 * 爆心已经在实心船块上才跳过该船，避免和直接命中船壳叠两次。空盒子里的空气不算。
	 */
	public static void splashNearbyShips(ServerLevel level, @Nullable Entity source, Vec3 pos, float power,
										 @Nullable Vec3 impulseDir) {
		splashNearbyShips(level, source, pos, power, impulseDir, true);
	}

	public static void splashNearbyShips(ServerLevel level, @Nullable Entity source, Vec3 pos, float power,
										 @Nullable Vec3 impulseDir, boolean debitAi) {
		if (level == null || pos == null || !VS2ReflectionHelper.isVS2Present()) return;
		if (source != null && !WeaponFxGate.isOurWeapon(source)) return;
		if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) return;
		float base = Math.max(2.0F, Math.min(power, MAX_SHELL_POWER));
		double radius = Math.max(12.0, Math.min(base * 2.0, 72.0));
		long originShip = VsPhysics.shipId(VsPhysics.shipAt(level, BlockPos.containing(pos)));
		boolean originSolid = originOnSolid(level, pos);
		long launchShip = source != null ? BreadMissileVsSafety.launchShipId(source) : 0L;
		Vec3 fallbackDir = impulseDir != null && impulseDir.lengthSqr() > 1.0e-8
				? impulseDir : new Vec3(0.0, -1.0, 0.0);

		Object[] hitShip = new Object[MAX_SPLASH_SHIPS];
		AABB[] hitBox = new AABB[MAX_SPLASH_SHIPS];
		double[] hitDist = new double[MAX_SPLASH_SHIPS];
		int n = 0;
		double worst = -1.0;
		int worstI = 0;
		for (Object ship : VsPhysics.allShips(level)) {
			long id = VsPhysics.shipId(ship);
			if (id <= 0L) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) continue;
			double dist = closestOnAabb(box, pos).distanceTo(pos);
			if (dist > radius) continue;
			if (id == originShip && dist < 2.0 && originSolid) continue;
			if (launchShip != 0L && id == launchShip) continue;
			if (n < MAX_SPLASH_SHIPS) {
				hitShip[n] = ship;
				hitBox[n] = box;
				hitDist[n] = dist;
				if (dist > worst) {
					worst = dist;
					worstI = n;
				}
				n++;
				continue;
			}
			if (dist >= worst) continue;
			hitShip[worstI] = ship;
			hitBox[worstI] = box;
			hitDist[worstI] = dist;
			worst = hitDist[0];
			worstI = 0;
			for (int i = 1; i < MAX_SPLASH_SHIPS; i++) {
				if (hitDist[i] > worst) {
					worst = hitDist[i];
					worstI = i;
				}
			}
		}

		for (int i = 0; i < n; i++) {
			Vec3 hull = hullSolidTowardCore(level, hitShip[i], pos, hitBox[i]);
			double dist = hull.distanceTo(pos);
			float p = (float) (base * Mth.clamp(1.0 - dist / radius, 0.35, 1.0));
			explodeAt(level, source, hull, p);
			Vec3 punch = hull.subtract(pos);
			if (punch.lengthSqr() < 1.0e-6) punch = fallbackDir;
			punchShip(level, VsPhysics.shipId(hitShip[i]), punch, impulseFor(p));
			if (debitAi) {
				AiCombatMass.onBurst(level, pos.x, pos.y, pos.z, p, source, VsPhysics.shipId(hitShip[i]));
			}
		}
	}

	public static long nearestShipId(ServerLevel level, Vec3 pos, double radius) {
		if (level == null || pos == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
		double best = radius;
		long bestId = 0L;
		for (Object ship : VsPhysics.allShips(level)) {
			long id = VsPhysics.shipId(ship);
			if (id <= 0L) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) continue;
			double dist = closestOnAabb(box, pos).distanceTo(pos);
			if (dist < best) {
				best = dist;
				bestId = id;
			}
		}
		return bestId;
	}

	public static void punchShip(ServerLevel level, long shipId, Vec3 dir, float impulse) {
		if (level == null || shipId == 0L || dir == null || dir.lengthSqr() < 1.0e-8) return;
		try {
			Object ship = VS2ReflectionHelper.getShipById(level, shipId);
			if (ship != null) VsPhysics.applyForce(ship, dir.normalize().scale(impulse));
		} catch (Throwable ignored) {}
	}

	private static void explodeAt(ServerLevel level, Entity source, Vec3 pos, float power) {
		if (level == null || pos == null) return;
		if (source != null && !WeaponFxGate.isOurWeapon(source)) return;
		if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) return;
		float p = Math.max(2.0F, Math.min(power, MAX_SHELL_POWER));
		BlockPos bp = BlockPos.containing(pos);
		if (!level.getChunkSource().hasChunk(bp.getX() >> 4, bp.getZ() >> 4)) {
			try {
				level.explode(source, pos.x, pos.y, pos.z, Math.min(p, 4.0F), Level.ExplosionInteraction.NONE);
			} catch (Throwable ignored) {}
			return;
		}
		try {
			ShellExplosion explosion = new ShellExplosion(
					level, source, null,
					pos.x, pos.y, pos.z,
					p,
					false,
					CBCConfigs.SERVER.munitions.damageRestriction.get().explosiveInteraction());
			CreateBigCannons.handleCustomExplosion(level, explosion);
		} catch (Throwable t) {
			RadarAddonLog.warn("[TaovHeBlast] ShellExplosion failed: " + t.getClass().getSimpleName());
			try {
				level.explode(source, pos.x, pos.y, pos.z, Math.min(p, 6.0F), Level.ExplosionInteraction.TNT);
			} catch (Throwable ignored) {}
		}
	}

	private static Vec3 hullSolidTowardCore(ServerLevel level, Object ship, Vec3 from, AABB box) {
		Vec3 onBox = closestOnAabb(box, from);
		Vec3 core = VS2ReflectionHelper.getShipPos(ship);
		if (core == null) core = box.getCenter();
		ServerLevel yard = VS2ReflectionHelper.getShipyardLevel(ship);
		if (yard == null) yard = level;
		Vec3 dir = core.subtract(onBox);
		if (dir.lengthSqr() < 1.0e-6) return core;
		Vec3 step = dir.normalize().scale(1.0);
		int n = Math.min(48, (int) dir.length() + 6);
		Vec3 p = onBox;
		for (int i = 0; i < n; i++) {
			p = p.add(step);
			BlockPos worldBp = BlockPos.containing(p);
			BlockPos yardPos = VS2ReflectionHelper.worldToShipyard(ship, worldBp);
			if (yardPos == null) continue;
			if (!yard.getChunkSource().hasChunk(yardPos.getX() >> 4, yardPos.getZ() >> 4)) continue;
			var st = yard.getBlockState(yardPos);
			if (!WeaponSolids.passesThrough(st) && st.getDestroySpeed(yard, yardPos) >= 0.0F) {
				return p;
			}
		}
		return core;
	}

	private static Vec3 closestOnAabb(AABB box, Vec3 pos) {
		return new Vec3(
				Mth.clamp(pos.x, box.minX, box.maxX),
				Mth.clamp(pos.y, box.minY, box.maxY),
				Mth.clamp(pos.z, box.minZ, box.maxZ));
	}

	private static float impulseFor(float power) {
		if (power >= 28.0F) return PENETRATOR_IMPULSE;
		if (power >= 15.0F) return VLS_IMPULSE;
		if (power >= 13.0F) return AGM2_IMPULSE;
		return AGM1_IMPULSE;
	}

	private static long resolveStrikeShip(ServerLevel level, @Nullable Entity source, Vec3 pos, float power) {
		if (!VS2ReflectionHelper.isVS2Present()) return 0L;
		float base = Math.max(2.0F, Math.min(power, MAX_SHELL_POWER));
		double reach = Math.max(12.0, Math.min(base * 2.0, 72.0));
		long launch = source != null ? BreadMissileVsSafety.launchShipId(source) : 0L;
		long nbt = 0L;
		if (source != null) {
			CompoundTag tag = source.getPersistentData();
			nbt = tag.getLong("target_ship");
			if (nbt == 0L) nbt = tag.getLong("ai_target_ship");
		}
		if (nbt != 0L && nbt != launch && shipWithin(level, nbt, pos, reach)) return nbt;
		long at = VsPhysics.shipId(VsPhysics.shipAt(level, BlockPos.containing(pos)));
		if (at != 0L && at != launch) return at;
		double best = reach;
		long bestId = 0L;
		for (Object ship : VsPhysics.allShips(level)) {
			long id = VsPhysics.shipId(ship);
			if (id <= 0L || id == launch) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null) continue;
			double dist = closestOnAabb(box, pos).distanceTo(pos);
			if (dist < best) {
				best = dist;
				bestId = id;
			}
		}
		return bestId;
	}

	private static boolean blastHull(ServerLevel level, @Nullable Entity source, Vec3 pos, float power, long shipId) {
		Object ship = shipById(level, shipId);
		if (ship == null) return false;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box == null) return false;
		Vec3 hull = hullSolidTowardCore(level, ship, pos, box);
		explodeAt(level, source, hull, power);
		Vec3 punch = hull.subtract(pos);
		if (punch.lengthSqr() < 1.0e-6) punch = new Vec3(0.0, -1.0, 0.0);
		punchShip(level, shipId, punch, impulseFor(power));
		return true;
	}

	private static boolean originOnSolid(ServerLevel level, Vec3 pos) {
		BlockPos bp = BlockPos.containing(pos);
		Object ship = VsPhysics.shipAt(level, bp);
		if (ship == null) return false;
		ServerLevel yard = VS2ReflectionHelper.getShipyardLevel(ship);
		if (yard == null) yard = level;
		BlockPos yardPos = VS2ReflectionHelper.worldToShipyard(ship, bp);
		if (yardPos == null) return false;
		if (!yard.getChunkSource().hasChunk(yardPos.getX() >> 4, yardPos.getZ() >> 4)) return false;
		var st = yard.getBlockState(yardPos);
		return !WeaponSolids.passesThrough(st) && st.getDestroySpeed(yard, yardPos) >= 0.0F;
	}

	private static boolean shipWithin(ServerLevel level, long shipId, Vec3 pos, double radius) {
		Object ship = shipById(level, shipId);
		if (ship == null) return false;
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box == null) return false;
		return closestOnAabb(box, pos).distanceTo(pos) <= radius;
	}

	@Nullable
	private static Object shipById(ServerLevel level, long shipId) {
		if (shipId == 0L) return null;
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
		return ship;
	}
}
