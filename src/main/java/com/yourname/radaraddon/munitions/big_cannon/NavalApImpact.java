package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineDiagLog;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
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
 * 巨口径穿甲：跳飞 / 破碎 / 装甲塞 / 延时舱内爆。顶层类，禁止内部 record。
 */
public final class NavalApImpact {

	public static final String NBT_LAYERS = "naval_ap_layers";
	private static final int CABIN_LAYERS = 4;
	private static final int DELAY_TICKS = 6;
	private static final double OBLIQUE_ALWAYS = Math.cos(Math.toRadians(75.0));
	private static final double OBLIQUE_MAYBE = Math.cos(Math.toRadians(55.0));

	private NavalApImpact() {}

	public static boolean tryMagazine(AbstractBigCannonProjectile self, BlockState state, BlockHitResult hit) {
		if (state == null || hit == null || self == null) {
			return false;
		}
		if (!state.is(RadarAddonMod.AMMO_MAGAZINE.get())) {
			return false;
		}
		Level level = self.level();
		if (level == null || level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return true;
		}
		BlockPos pos = hit.getBlockPos();
		com.yourname.radaraddon.magazine.MagazineBreakCause.markAp(pos);
		level.destroyBlock(pos, false);
		return true;
	}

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
		BlockArmorPropertiesProvider blockArmor = BlockArmorPropertiesHandler.getProperties(state);
		boolean unbreakable = ctx.griefState() == CBCCfgMunitions.GriefState.NO_DAMAGE
				|| state.getDestroySpeed(level, pos) == -1.0F;
		Vec3 curVel = self.getDeltaMovement().add(accel);
		Vec3 normal = CBCUtils.getSurfaceNormalVector(level, hit);
		double velMag = curVel.length();
		Vec3 velDir = velMag > 1.0e-6 ? curVel.scale(1.0 / velMag) : new Vec3(0.0, -1.0, 0.0);
		double incidence = Math.max(0.0, velDir.dot(normal.scale(-1.0)));
		double mass = self.getProjectileMass();
		double bonusMomentum = 1.0 + Math.max(0.0,
				(velMag - CBCConfigs.SERVER.munitions.minVelocityForPenetrationBonus.getF())
						* CBCConfigs.SERVER.munitions.penetrationBonusScale.getF());
		double incidentVel = velMag * incidence;
		double momentum = mass * incidentVel * bonusMomentum;
		double toughness = blockArmor.toughness(level, state, pos, true);
		double toughnessPenalty = toughness - momentum;
		double hardnessPenalty = blockArmor.hardness(level, state, pos, true) - ballistics.penetration();
		boolean forcePen = (ballistics.durabilityMass() * ballistics.penetration()) > toughness;
		boolean canBounce = CBCConfigs.SERVER.munitions.projectilesCanBounce.get();
		boolean blockBroken = toughnessPenalty < 0.01 && !unbreakable;

		NavalArmorHitKind kind = classify(incidence, hardnessPenalty, ballistics.toughness(),
				blockBroken, forcePen, surfaceImpact, canBounce, level);
		AbstractCannonProjectile.ImpactResult.KinematicOutcome outcome = kinematics(kind);
		boolean shatter = kind == NavalArmorHitKind.SHATTER;

		float durabilityPenalty = forcePen
				? 0.33F * (float) toughness / (float) Math.max(1.0e-4, incidentVel)
				: ((float) Math.max(0.0, hardnessPenalty) + 1.0F) * (float) toughness
				/ (float) Math.max(1.0e-4, incidentVel);
		state.onProjectileHit(level, state, hit, (Projectile) self);

		if (!level.isClientSide()) {
			boolean bounced = outcome == AbstractCannonProjectile.ImpactResult.KinematicOutcome.BOUNCE;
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
			self.setProjectileMass(incidentVel < 1.0e-4 ? 0.0F : Math.max(self.getProjectileMass() - durabilityPenalty, 0.0F));
			if (!level.isClientSide() && ctx.griefState() != CBCCfgMunitions.GriefState.NO_DAMAGE) {
				NavalShellBreach.punchLayer(level, pos, hit.getDirection());
			}
			armOrBurst(self, hitLoc, true);
		} else {
			if (outcome == AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP) {
				self.setProjectileMass(0.0F);
			} else {
				self.setProjectileMass(incidentVel < 1.0e-4 ? 0.0F
						: Math.max(self.getProjectileMass() - durabilityPenalty / 2.0F, 0.0F));
			}
			Vec3 spallLoc = hitLoc.add(velDir.scale(2.0));
			if (!level.isClientSide()) {
				if (kind == NavalArmorHitKind.SHATTER && level instanceof ServerLevel sl) {
					NavalBurst.shatter(sl, self, spallLoc);
				} else {
					ImpactExplosion explosion = new ImpactExplosion(level, self, self.indirectArtilleryFire(false),
							spallLoc.x, spallLoc.y, spallLoc.z, 2.0F, Level.ExplosionInteraction.NONE);
					CreateBigCannons.handleCustomExplosion(level, explosion);
				}
				SoundType sound = state.getSoundType();
				level.playSound(null, spallLoc.x, spallLoc.y, spallLoc.z, sound.getBreakSound(),
						SoundSource.BLOCKS, sound.getVolume(), sound.getPitch());
			}
			if (kind == NavalArmorHitKind.STOP && layersOf(self) >= 1) {
				armOrBurst(self, hitLoc, false);
			}
		}
		return new AbstractCannonProjectile.ImpactResult(outcome, shatter);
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

	private static NavalArmorHitKind classify(double incidence, double hardnessPenalty, float toughness,
			boolean blockBroken, boolean forcePen, boolean surface, boolean canBounce, Level level) {
		if (surface && canBounce && !forcePen) {
			if (incidence < OBLIQUE_ALWAYS) {
				return NavalArmorHitKind.RICOCHET;
			}
			if (incidence < OBLIQUE_MAYBE && level.getRandom().nextFloat() < (float) (1.0 - incidence / OBLIQUE_MAYBE) * 0.65F) {
				return NavalArmorHitKind.RICOCHET;
			}
		}
		if (surface && !forcePen && hardnessPenalty > toughness && !blockBroken) {
			return NavalArmorHitKind.SHATTER;
		}
		if (blockBroken && !level.isClientSide()) {
			return NavalArmorHitKind.PLUG;
		}
		return NavalArmorHitKind.STOP;
	}

	private static AbstractCannonProjectile.ImpactResult.KinematicOutcome kinematics(NavalArmorHitKind kind) {
		return switch (kind) {
			case RICOCHET -> AbstractCannonProjectile.ImpactResult.KinematicOutcome.BOUNCE;
			case PLUG -> AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE;
			default -> AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP;
		};
	}

	private static void armOrBurst(AbstractBigCannonProjectile self, Position at, boolean penetrated) {
		if (penetrated) {
			CompoundTag nbt = self.getPersistentData();
			int layers = nbt.getInt(NBT_LAYERS) + 1;
			nbt.putInt(NBT_LAYERS, layers);
			if (self instanceof NavalApShotProjectile) {
				onShotPenetrate(self, new Vec3(at.x(), at.y(), at.z()));
				return;
			}
			if (self instanceof NavalApShellProjectile shell) {
				if (shell.getExplosionCountdown() < 0) {
					shell.setExplosionCountdown(DELAY_TICKS);
				}
				if (layers >= CABIN_LAYERS) {
					shell.setExplosionCountdown(0);
				}
			}
			return;
		}
		if (self instanceof NavalApShellProjectile shell && layersOf(self) >= 1) {
			shell.setExplosionCountdown(0);
		}
	}

	private static int layersOf(AbstractBigCannonProjectile self) {
		return self.getPersistentData().getInt(NBT_LAYERS);
	}
}
