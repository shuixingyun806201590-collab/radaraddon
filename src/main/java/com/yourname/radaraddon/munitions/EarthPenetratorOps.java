package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.Registries;

import java.util.List;

/**
 * 钻地弹：过安全引信后沿速度穿甲（7 层铁当量），再按大于垂发的 HE 引爆；
 * 或者引信后连续 2 秒速度接近 0 也引爆。VS 船坞实心块与 TAOV AI 质量都吃。
 */
public final class EarthPenetratorOps {

	public static final float IRON_LAYERS = 7.0F;
	public static final float IRON_RESIST = 6.0F;
	public static final int STALL_TICKS = 40;
	public static final double STALL_SPEED = 0.08;
	public static final float POWER = 32.0F;
	public static final float ENTITY_DAMAGE = 140.0F;
	public static final double ENTITY_RADIUS = 28.0;

	public static final String NBT_BUDGET = "radaraddon_ep_budget";
	public static final String NBT_STALL = "radaraddon_ep_stall";
	public static final String NBT_BOOM = "radaraddon_ep_boom";
	public static final String NBT_LAST = "radaraddon_ep_last";

	private EarthPenetratorOps() {}

	public static void arm(Entity e) {
		if (e == null) return;
		CompoundTag nbt = e.getPersistentData();
		if (!nbt.contains(NBT_BUDGET)) {
			nbt.putFloat(NBT_BUDGET, IRON_LAYERS);
		}
	}

	public static void tick(AbstractArrow arrow) {
		if (arrow == null || arrow.level().isClientSide() || !arrow.isAlive()) return;
		if (arrow.getPersistentData().getBoolean(NBT_BOOM)) return;
		arm(arrow);
		if (BombDropSafe.blockDetonation(arrow)) {
			BreadMissileVsSafety.clearInGround(arrow);
			return;
		}
		if (!(arrow.level() instanceof ServerLevel sl)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;

		long skip = BreadMissileVsSafety.launchShipId(arrow);
		Vec3 pos = arrow.position();
		Vec3 vel = arrow.getDeltaMovement();
		boolean inShip = FireSpreadHandler.shouldPassThroughShips(sl, pos, arrow.getBoundingBox(), skip);
		arrow.setNoPhysics(inShip);

		if (vel.lengthSqr() < STALL_SPEED * STALL_SPEED) {
			int s = arrow.getPersistentData().getInt(NBT_STALL) + 1;
			arrow.getPersistentData().putInt(NBT_STALL, s);
			if (s >= STALL_TICKS) {
				detonate(arrow, pos);
				return;
			}
		} else {
			arrow.getPersistentData().putInt(NBT_STALL, 0);
		}

		Vec3 from = new Vec3(arrow.xo, arrow.yo, arrow.zo);
		Vec3 to = pos.add(vel);
		if (from.distanceToSqr(to) < 1.0e-8) {
			to = pos.add(0, -0.4, 0);
		}
		pierceSegment(arrow, sl, from, to, skip);
	}

	public static void onBlockHit(AbstractArrow arrow, BlockHitResult hit) {
		if (arrow == null || arrow.level().isClientSide()) return;
		arm(arrow);
		BreadMissileVsSafety.clearInGround(arrow);
		if (BombDropSafe.blockDetonation(arrow)) {
			nudge(arrow);
			return;
		}
		if (!(arrow.level() instanceof ServerLevel sl) || hit == null) return;
		long skip = BreadMissileVsSafety.launchShipId(arrow);
		Vec3 at = hit.getLocation();
		if (at == null) at = Vec3.atCenterOf(hit.getBlockPos());
		Vec3 vel = arrow.getDeltaMovement();
		Vec3 to = at.add(vel.lengthSqr() > 1.0e-8 ? vel.normalize().scale(1.2) : new Vec3(0, -1.2, 0));
		pierceSegment(arrow, sl, at, to, skip);
	}

	public static void onStuck(AbstractArrow arrow) {
		if (arrow == null || arrow.level().isClientSide()) return;
		if (BombDropSafe.blockDetonation(arrow) || BreadMissileVsSafety.skipLaunchInGround(arrow)) {
			BreadMissileVsSafety.clearInGround(arrow);
			return;
		}
		tick(arrow);
		if (arrow.isAlive()) {
			BreadMissileVsSafety.clearInGround(arrow);
		}
	}

	public static void detonate(Entity source, Vec3 at) {
		if (source == null || at == null) return;
		// FAB-3000 / FAB-9000 / GBU-57 pierce here too; their scaled terminal effects live in HeavyBombOps.
		if (com.yourname.radaraddon.munitions.heavy.HeavyBombOps.handles(source)) {
			com.yourname.radaraddon.munitions.heavy.HeavyBombOps.detonate((com.yourname.radaraddon.munitions.heavy.HeavyBombEntity) source, at);
			return;
		}
		if (source.getPersistentData().getBoolean(NBT_BOOM)) return;
		source.getPersistentData().putBoolean(NBT_BOOM, true);
		if (!(source.level() instanceof ServerLevel sl)) {
			if (!source.level().isClientSide()) source.discard();
			return;
		}
		if (BreadMissileVsSafety.isOwnShipBlast(source, at)) {
			source.getPersistentData().putBoolean(NBT_BOOM, false);
			return;
		}
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(source,at,POWER)) return;
		WeaponSpectacle.from(sl, at.x, at.y, at.z, source);
		Vec3 impulse = source.getDeltaMovement();
		if (impulse.lengthSqr() < 1.0e-6) impulse = new Vec3(0, -1, 0);
		long shipId = AgmVsBlastHelper.targetShipId(source);
		float power = POWER;
		try {
			AgmVsBlastHelper.sphereBlast(sl, source, at, power, shipId, impulse);
		} catch (Throwable ignored) {
			TaovHeBlast.detonate(sl, source, at, power);
			TaovHeBlast.splashNearbyShips(sl, source, at, power, impulse);
		}
		hurtLiving(sl, source, at);
		// JDAM 走原版 BLOCK 爆炸（22/26）。钻地弹当量 32，但之前只靠 480 格封顶的坑，外圈焦化还没轮到额度就没了。


		if (!source.level().isClientSide()) {
			source.discard();
		}
	}

	private static void pierceSegment(AbstractArrow arrow, ServerLevel sl, Vec3 from, Vec3 to, long skip) {
		if (arrow.getPersistentData().getBoolean(NBT_BOOM)) return;
		Vec3 delta = to.subtract(from);
		double len = Math.sqrt(delta.lengthSqr());
		int steps = Math.max(2, Math.min(32, (int) Math.ceil(len / 0.45) + 1));
		Vec3 step = delta.scale(1.0 / steps);
		Vec3 p = from;
		for (int i = 0; i <= steps; i++) {
			if (tryPunchWorld(arrow, sl, BlockPos.containing(p), skip)) return;
			if (tryPunchShips(arrow, sl, p, skip)) return;
			p = p.add(step);
		}
	}

	private static boolean tryPunchWorld(AbstractArrow arrow, ServerLevel sl, BlockPos pos, long skip) {
		if (!FireSpreadHandler.chunkReady(sl, pos)) return false;
		Object managing = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		if (managing != null) {
			long id = VS2ReflectionHelper.getShipId(managing);
			if (skip != 0L && id == skip) return false;
			return consume(arrow, sl, pos);
		}
		return consume(arrow, sl, pos);
	}

	private static boolean tryPunchShips(AbstractArrow arrow, ServerLevel sl, Vec3 world, long skip) {
		if (!VS2ReflectionHelper.isVS2Present()) return false;
		List<Object> ships = VS2ReflectionHelper.getAllShips(sl);
		if (ships == null) return false;
		for (Object ship : ships) {
			long id = VS2ReflectionHelper.getShipId(ship);
			if (id == 0L || id == -1L || (skip != 0L && id == skip)) continue;
			AABB box = VS2ReflectionHelper.getShipAABB(ship);
			if (box == null || !box.inflate(0.35).contains(world)) continue;
			Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
			if (yard == null) continue;
			BlockPos yp = BlockPos.containing(yard);
			if (!FireSpreadHandler.chunkReady(sl, yp)) continue;
			if (consume(arrow, sl, yp)) return true;
		}
		return false;
	}

	/**
	 * 船坞格上的爆心在千万坐标，玩家看不到坑，船体也不掉块。
	 * 爆心用弹体世界坐标；接触点在船坞时再按船坞格挖一圈。
	 */
    private static void boom(AbstractArrow arrow,ServerLevel level,BlockPos pos) {
        Vec3 at=pos==null?arrow.position():Vec3.atCenterOf(pos);
        Object ship=pos==null?null:com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,pos);
        if(ship!=null){Vec3 world=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,at,false);if(world==null)return;at=world;}
        detonate(arrow,at);
    }

	/** @return true if the bomb detonated */
	private static boolean consume(AbstractArrow arrow, ServerLevel sl, BlockPos pos) {
		BlockState st = sl.getBlockState(pos);
		if (WeaponSolids.passesThrough(st)) return false;
		if (FireSpreadHandler.isOurFire(st) || st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) return false;
		float eq = ironEq(sl, pos, st);
		if (eq <= 0.0F) return false;
		long key = pos.asLong();
		if (arrow.getPersistentData().getLong(NBT_LAST) == key) return false;
		arrow.getPersistentData().putLong(NBT_LAST, key);

		float budget = arrow.getPersistentData().contains(NBT_BUDGET)
				? arrow.getPersistentData().getFloat(NBT_BUDGET)
				: IRON_LAYERS;
		if (eq >= 90.0F) {
			boom(arrow, sl, pos);
			return true;
		}
        if(budget < eq){boom(arrow,sl,pos);return true;}
        punch(sl,pos,st);
        if(!sl.getBlockState(pos).isAir()){boom(arrow,sl,pos);return true;}
        budget -= eq;
		arrow.getPersistentData().putFloat(NBT_BUDGET, budget);
		nudge(arrow);
		BreadMissileVsSafety.clearInGround(arrow);
		if (budget <= 0.0F) {
			boom(arrow, sl, pos);
			return true;
		}
		return false;
	}

	/** Runtime bridge: caller has prepared the exact cell, no motion or detonation side effects. */
	public static float logicalResistance(ServerLevel sl, BlockPos pos, BlockState st) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl) || !FireSpreadHandler.chunkReady(sl,pos)) return 99;
		return ironEq(sl,pos,st);
	}
	public static void logicalPunch(ServerLevel sl, BlockPos pos) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl) || !FireSpreadHandler.chunkReady(sl,pos)) return;
		BlastDestroyPass.breakSolid(sl,pos);
	}

	private static float ironEq(ServerLevel sl, BlockPos pos, BlockState st) {
		float dest = st.getDestroySpeed(sl, pos);
		if (dest < 0.0F) return 99.0F;
		float resist = st.getBlock().getExplosionResistance();
		if (resist >= 1200.0F && dest > 20.0F) return 99.0F;
		float eq = resist / IRON_RESIST;
		eq = Math.max(eq, cbcToughnessEq(sl, pos, st));
		if (st.is(Blocks.IRON_BLOCK) || st.is(Blocks.IRON_BARS) || st.is(Blocks.IRON_DOOR)
				|| st.is(Blocks.IRON_TRAPDOOR)) {
			eq = Math.max(eq, 1.0F);
		}
		return Mth.clamp(eq, 0.25F, 8.0F);
	}

	/** CBC 装甲用反射，避免本类常量池硬引用 createbigcannons（neighborChanged CNF）。 */
	private static float cbcToughnessEq(ServerLevel sl, BlockPos pos, BlockState st) {
		try {
			Class<?> handler = Class.forName(
					"rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler",
					false, EarthPenetratorOps.class.getClassLoader());
			Object props = handler.getMethod("getProperties", BlockState.class).invoke(null, st);
			if (props == null) return 0.0F;
			Object raw = props.getClass()
					.getMethod("toughness", net.minecraft.world.level.Level.class, BlockState.class, BlockPos.class, boolean.class)
					.invoke(props, sl, st, pos, true);
			if (raw instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() > 0.0) {
				return (float) (n.doubleValue() / 8.0);
			}
		} catch (Throwable ignored) {
		}
		return 0.0F;
	}

	/** 原版方块爆炸，威力高于 JDAM-2 的 26。船坞坐标不在这里炸。 */

	private static void punch(ServerLevel sl, BlockPos pos, BlockState st) {
		BlastDestroyPass.breakSolid(sl, pos);
	}

	private static void nudge(AbstractArrow arrow) {
		Vec3 v = arrow.getDeltaMovement();
		if (v.lengthSqr() < 1.0e-8) v = new Vec3(0, -0.35, 0);
		Vec3 n = v.normalize().scale(0.45);
		arrow.setPos(arrow.getX() + n.x, arrow.getY() + n.y, arrow.getZ() + n.z);
		arrow.setDeltaMovement(v.scale(0.92));
		arrow.hasImpulse = true;
		BreadMissileVsSafety.clearInGround(arrow);
	}

	private static void hurtLiving(ServerLevel sl, Entity source, Vec3 center) {
		hurtLiving(sl, source, center, ENTITY_DAMAGE, ENTITY_RADIUS);
	}

	/** Same shielded falloff as the penetrator, with a scaled peak damage and radius (heavy bombs). */
	public static void hurtLiving(ServerLevel sl, Entity source, Vec3 center, float damage, double radius) {
		final Vec3 _world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(sl, center);
		final Vec3 _at = _world != null ? _world : center;
		final Vec3 _ray = com.yourname.radaraddon.destruction.LegacyBlastShield.center(sl, source, center.x, center.y, center.z);
		AABB box = new AABB(_at, _at).inflate(radius);
		List<LivingEntity> found = sl.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
		for (LivingEntity ent : found) {
			double dist = ent.position().distanceTo(_at);
			if (dist > radius) continue;
			float falloff = (float) (1.0 - dist / radius);
			float s = 0f;
			if (_world != null && _ray != null) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(sl, _ray, ent);
			if (s > 0f) ent.hurt(new DamageSource(sl.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
							.getHolderOrThrow(DamageTypes.EXPLOSION)),
					(float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(damage * (0.35F + 0.65F * falloff), s));
		}
	}
}
