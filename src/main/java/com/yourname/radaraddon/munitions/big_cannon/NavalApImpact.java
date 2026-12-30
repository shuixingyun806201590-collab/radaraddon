package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.destruction.BlastWorldPoint;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ImpactExplosion;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.network.ClientboundPlayBlockHitEffectPacket;
import rbasamoyai.createbigcannons.utils.CBCUtils;

/**
 * 巨口径穿甲（NG-N3）：按剩余能量逐层判穿。顶层类，禁止内部 record。
 * <p>
 * 首次着靶记整发预算（{@link NavalApEnergy#budget}），每层按 CBC 块装甲（韧性/硬度/斜角）扣代价：
 * 够就打掉这一层继续穿（能量有富余时破坏剂量放大，塞子打不掉不再直接停死）；不够就停。
 * AP 弹穿过第一层后在弹道前方 {@link NavalApEnergy#CABIN_DEPTH} 格处舱内爆（6 tick 兜底），
 * 中途停下立即舱内爆；实心弹只穿不炸。弹在服务端减速 = √(剩余/原预算)。
 */
public final class NavalApImpact {

	public static final String NBT_LAYERS = "naval_ap_layers";
	/** 可选键：整发预算 / 剩余预算 / 舱内爆点（世界坐标）。旧档没有就按首次着靶初始化。 */
	public static final String NBT_ENERGY0 = "naval_ap_energy0";
	public static final String NBT_ENERGY = "naval_ap_energy";
	public static final String NBT_FUSE = "naval_ap_fuse";
	static final int DELAY_TICKS = 6;
	private static final double OBLIQUE_ALWAYS = Math.cos(Math.toRadians(75.0));
	private static final double OBLIQUE_MAYBE = Math.cos(Math.toRadians(55.0));

	private NavalApImpact() {}

	public static AbstractCannonProjectile.ImpactResult apply(
			AbstractBigCannonProjectile self,
			Vec3 accel,
			boolean surfaceImpact,
			BallisticPropertiesComponent ballistics,
			ProjectileContext ctx,
			BlockState state,
			BlockHitResult hit) {
		BlockPos pos = hit.getBlockPos();
		Vec3 hitLoc = hit.getLocation();
		Level level = self.level();
		if (com.yourname.radaraddon.eventplatform.EventHullGuard.blocks(level, pos, self))
			return new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		// TR-4 履带格：巨口径穿甲一发打断 / 打坏（不拆方块，弹照常穿过去、不耗本层预算）
		// WD-1 受保护的车轮 / 汽车轮胎 / 起落架机轮格同样：WheelArmor.hit 只在受保护的车轮格上打一发并返回 true（履带格在前面短路、不进它），
		// 然后走同一个 PENETRATE 返回（车轮格上 TrackArmor.hit 不是履带格、直接返回）
		if (!level.isClientSide && (com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(state)
				|| com.yourname.radaraddon.vehicle.wheel.WheelArmor.hit(level, pos, hitLoc,
						com.yourname.radaraddon.vehicle.wheel.TrackDamage.BIG_AP, false, self.getDeltaMovement().add(accel).scale(20.0)))) {
			com.yourname.radaraddon.vehicle.wheel.TrackArmor.hit(level, pos, hitLoc,
					com.yourname.radaraddon.vehicle.wheel.TrackDamage.BIG_AP, false, self.getDeltaMovement().add(accel).scale(20.0));
			return new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
		}
		BlockArmorPropertiesProvider blockArmor = BlockArmorPropertiesHandler.getProperties(state);
		boolean noGrief = ctx.griefState() == CBCCfgMunitions.GriefState.NO_DAMAGE;
		boolean unbreakable = noGrief || state.getDestroySpeed(level, pos) == -1.0F;
		Vec3 curVel = self.getDeltaMovement().add(accel);
		Vec3 normal = CBCUtils.getSurfaceNormalVector(level, hit);
		double velMag = curVel.length();
		Vec3 velDir = velMag > 1.0e-6 ? curVel.scale(1.0 / velMag) : new Vec3(0.0, -1.0, 0.0);
		double incidence = Math.max(0.0, velDir.dot(normal.scale(-1.0)));
		double toughness = blockArmor.toughness(level, state, pos, true);
		double hardness = blockArmor.hardness(level, state, pos, true);
		boolean forcePen = (ballistics.durabilityMass() * ballistics.penetration()) > toughness;
		boolean canBounce = CBCConfigs.SERVER.munitions.projectilesCanBounce.get();

		CompoundTag nbt = self.getPersistentData();
		int layers = nbt.getInt(NBT_LAYERS);
		if (!nbt.contains(NBT_ENERGY0)) {
			double e0 = NavalApEnergy.budget(self.getProjectileMass(), velMag,
					CBCConfigs.SERVER.munitions.minVelocityForPenetrationBonus.getF(),
					CBCConfigs.SERVER.munitions.penetrationBonusScale.getF());
			nbt.putDouble(NBT_ENERGY0, e0);
			nbt.putDouble(NBT_ENERGY, e0);
		}
		double initial = nbt.getDouble(NBT_ENERGY0);
		double remaining = nbt.getDouble(NBT_ENERGY);
		double cost = NavalApEnergy.cost(toughness, hardness, ballistics.penetration(), incidence);

		NavalArmorHitKind kind = classify(layers, incidence, surfaceImpact, canBounce, forcePen, unbreakable,
				remaining, cost, hardness - ballistics.penetration(), ballistics.toughness(), level);
		if (!level.isClientSide()) {
			// SFX-HIT-1 card 3.2-1: only tag this hit; the clipAndDamage call-site redirect reports it once (no packet here)
			com.yourname.radaraddon.sfx.hit.HitSfxCallTag.force(kind == NavalArmorHitKind.PLUG ? com.yourname.radaraddon.sfx.hit.HitSfxKind.PENETRATE
					: kind == NavalArmorHitKind.RICOCHET ? com.yourname.radaraddon.sfx.hit.HitSfxKind.RICOCHET
					: com.yourname.radaraddon.sfx.hit.HitSfxKind.NONPEN);
		}
		state.onProjectileHit(level, state, hit, (Projectile) self);

		if (!level.isClientSide()) {
			boolean bounced = kind == NavalArmorHitKind.RICOCHET;
			Vec3 effectNormal = bounced
					? curVel.subtract(normal.scale(normal.dot(curVel) * 1.7))
					: curVel.scale(-1.0);
			for (BlockState state1 : blockArmor.containedBlockStates(level, state, pos.immutable(), true)) {
				ctx.addPlayedEffect(new ClientboundPlayBlockHitEffectPacket(
						state1, self.getType(), bounced, true,
						hitLoc.x, hitLoc.y, hitLoc.z,
						(float) effectNormal.x, (float) effectNormal.y, (float) effectNormal.z));
			}
		}

		if (kind == NavalArmorHitKind.PLUG) {
			if (level.isClientSide()) {
				// 客户端只做预测，不改世界；服务端结果随同步纠正。
				return new AbstractCannonProjectile.ImpactResult(
						AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
			}
			double scale = NavalApEnergy.doseScale(remaining, cost);
			boolean cleared = NavalShellBreach.punchLayer(level, pos, hit.getDirection(), scale);
			double before = remaining;
			remaining = Math.max(0.0, remaining - cost);
			nbt.putDouble(NBT_ENERGY, remaining);
			if (!cleared) {
				// 保护区/不可破坏/区块未就绪：能量花在这层上，停在这里（AP 弹已穿过隔层就舱内爆）。
				return stop(self, level, state, hitLoc, velDir, layers);
			}
			layers++;
			nbt.putInt(NBT_LAYERS, layers);
			double keep = before > 0.0 ? Math.sqrt(remaining / before) : 0.0;
			self.setDeltaMovement(self.getDeltaMovement().scale(keep));
			onPenetrated(self, level, hitLoc, velDir, layers);
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
		}
		if (kind == NavalArmorHitKind.RICOCHET) {
			self.setProjectileMass(Math.max(self.getProjectileMass() * 0.5F, 0.0F));
			// 跳飞后速度变了，下一次着靶按新速度重新记预算。
			nbt.remove(NBT_ENERGY0);
			nbt.remove(NBT_ENERGY);
			if (!level.isClientSide()) {
				spall(self, level, state, hitLoc.add(velDir.scale(2.0)));
			}
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.BOUNCE, false);
		}
		if (kind == NavalArmorHitKind.SHATTER) {
			self.setProjectileMass(0.0F);
			if (!level.isClientSide() && level instanceof ServerLevel sl) {
				NavalWarhead.detonate(sl, self, hitLoc.add(velDir.scale(2.0)), NavalWarheadKind.SHATTER);
			}
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true);
		}
		if (level.isClientSide()) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		}
		return stop(self, level, state, hitLoc, velDir, layers);
	}

	/** 停下：碎片/音效；AP 弹已穿过至少一层就地舱内爆。 */
	private static AbstractCannonProjectile.ImpactResult stop(AbstractBigCannonProjectile self, Level level,
			BlockState state, Vec3 hitLoc, Vec3 velDir, int layers) {
		self.setProjectileMass(0.0F);
		self.getPersistentData().putDouble(NBT_ENERGY, 0.0);
		spall(self, level, state, hitLoc.add(velDir.scale(2.0)));
		if (self instanceof NavalApShellProjectile shell && layers >= 1) {
			shell.setExplosionCountdown(0);
		}
		return new AbstractCannonProjectile.ImpactResult(
				AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
	}

	private static void spall(AbstractBigCannonProjectile self, Level level, BlockState state, Vec3 at) {
		if (level.isClientSide()) {
			return;
		}
		ImpactExplosion explosion = new ImpactExplosion(level, self, self.indirectArtilleryFire(false),
				at.x, at.y, at.z, 2.0F, Level.ExplosionInteraction.NONE);
		CreateBigCannons.handleCustomExplosion(level, explosion);
		SoundType sound = state.getSoundType();
		level.playSound(null, at.x, at.y, at.z, sound.getBreakSound(),
				SoundSource.BLOCKS, sound.getVolume(), sound.getPitch());
	}

	private static void onPenetrated(AbstractBigCannonProjectile self, Level level, Vec3 hitLoc, Vec3 velDir, int layers) {
		if (level instanceof ServerLevel sl) {
			com.yourname.radaraddon.cannon.naval.NavalGunFx.send(sl,
					com.yourname.radaraddon.cannon.naval.NavalGunFxKinds.SPARK_AP, hitLoc, velDir, 1.0F);
		}
		if (self instanceof NavalApShotProjectile) {
			onShotPenetrate(self, hitLoc);
			return;
		}
		if (!(self instanceof NavalApShellProjectile shell) || layers != 1) {
			return;
		}
		// 第一层（外板/隔层）穿透：在世界坐标里记舱内爆点；6 tick 兜底。
		Vec3 worldHit = BlastWorldPoint.worldOrNull(level, hitLoc);
		Vec3 worldSelf = BlastWorldPoint.worldOrNull(level, self.position());
		if (worldHit != null) {
			Vec3 dir = velDir;
			if (worldSelf != null && worldHit.distanceToSqr(worldSelf) > 1.0e-4) {
				dir = worldHit.subtract(worldSelf).normalize();
			}
			Vec3 fuse = worldHit.add(dir.scale(NavalApEnergy.CABIN_DEPTH));
			CompoundTag tag = new CompoundTag();
			tag.putDouble("x", fuse.x);
			tag.putDouble("y", fuse.y);
			tag.putDouble("z", fuse.z);
			tag.putDouble("dx", dir.x);
			tag.putDouble("dy", dir.y);
			tag.putDouble("dz", dir.z);
			shell.getPersistentData().put(NBT_FUSE, tag);
		}
		if (shell.getExplosionCountdown() < 0) {
			shell.setExplosionCountdown(DELAY_TICKS);
		}
	}

	/**
	 * AP 弹每 tick（服务端）：弹已越过舱内爆点就在该点起爆。爆点是穿第一层时定下的世界坐标，
	 * 不移动弹体（不 pin 弹），只决定爆心。
	 */
	public static void tickFuse(NavalApShellProjectile shell) {
		Level level = shell.level();
		if (level.isClientSide() || shell.isRemoved() || !(level instanceof ServerLevel sl)
				|| !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		CompoundTag nbt = shell.getPersistentData();
		if (!nbt.contains(NBT_FUSE)) {
			return;
		}
		CompoundTag f = nbt.getCompound(NBT_FUSE);
		Vec3 fuse = new Vec3(f.getDouble("x"), f.getDouble("y"), f.getDouble("z"));
		Vec3 dir = new Vec3(f.getDouble("dx"), f.getDouble("dy"), f.getDouble("dz"));
		Vec3 now = BlastWorldPoint.worldOrNull(sl, shell.position());
		if (now == null || now.subtract(fuse).dot(dir) < 0.0) {
			return;
		}
		nbt.remove(NBT_FUSE);
		if (NavalWarhead.detonate(sl, shell, fuse, NavalWarheadKind.AP_CABIN) || shell.getPersistentData()
				.getBoolean("radaraddon_destruction_terminal")) {
			shell.discard();
		}
	}

	public static void onShotPenetrate(AbstractBigCannonProjectile self, Vec3 at) {
		if (!(self.level() instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		CompoundTag nbt = self.getPersistentData();
		if (nbt.getBoolean("naval_ap_shot_debit")) {
			return;
		}
		nbt.putBoolean("naval_ap_shot_debit", true);
		AiCombatMass.onPercent(sl, at.x, at.y, at.z, self, 0L, AiCombatMass.NAVAL_CANNON_FRACTION);
	}

	static NavalArmorHitKind classify(int layers, double incidence, boolean surface, boolean canBounce, boolean forcePen,
			boolean unbreakable, double remaining, double cost, double hardnessPenalty, float shellToughness,
			Level level) {
		if (unbreakable) {
			return NavalArmorHitKind.STOP;
		}
		if (layers == 0 && surface && canBounce && !forcePen) {
			if (incidence < OBLIQUE_ALWAYS) {
				return NavalArmorHitKind.RICOCHET;
			}
			if (incidence < OBLIQUE_MAYBE
					&& level.getRandom().nextFloat() < (float) (1.0 - incidence / OBLIQUE_MAYBE) * 0.65F) {
				return NavalArmorHitKind.RICOCHET;
			}
		}
		if (remaining >= cost) {
			return NavalArmorHitKind.PLUG;
		}
		if (layers == 0 && surface && hardnessPenalty > shellToughness) {
			return NavalArmorHitKind.SHATTER;
		}
		return NavalArmorHitKind.STOP;
	}
}
