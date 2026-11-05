package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.ai.AiMissileKind;
import com.yourname.radaraddon.ai.AiMissilePath;
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.ai.BvrAirShot;
import com.yourname.radaraddon.ai.BvrBioBurst;
import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The tactical AI's virtual weapons only (user 10-25 "只用虚空武器"): racks and dispensers are never used. Missiles: the same entities,
 * tags and guidance hand-off as FighterAirPilot.launchLegacy's spawned rounds (farmissile = radar FOX3, closemissile = IR FOX2), always
 * radar-guided for FOX3; FOX2 hands off a thermal capture when available, otherwise only an initial search direction. Gun: an own AiNoseGun in virtual mode (unlimited spawned rounds, its own burst /
 * cool-down and ally-on-line checks). Flares: the decoy cloud FighterAirPilot.spawnFallbackChaff throws when no dispenser fires.
 * Top-level class.
 */
public final class TacWeapons {
	private TacWeapons() {
	}

	/** One guided AAM at the target ship from in front of the nose. False when the path is blocked or the entity cannot be made. Also the ace's FOX2. */
	public static boolean missile(ServerLevel sl, Object ship, long myId, long targetId, Vec3 own, Vec3 nose, Vec3 target, boolean close) {
		if (targetId <= 0L || own == null || target == null) return false;
		if (!AiMissilePath.clear(sl, own, target)) return false;
        com.yourname.radaraddon.guidance.ir.IrCue irCue = close
                ? com.yourname.radaraddon.guidance.ir.IrVirtualLaunch.capture(sl, myId, targetId, own, nose) : null;
		ResourceLocation id = close ? BvrAirShot.CLOSE : BvrAirShot.FAR;
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
		Entity missile = type == null ? null : type.create(sl);
		if (missile == null) return false;
		Vec3 dir = close && nose != null && nose.lengthSqr() > 1.0e-8 ? nose.normalize() : BvrShotWindow.launchDir(own, target);
		if (dir == null || dir.lengthSqr() < 1.0e-8) dir = target.subtract(own).normalize();
		missile.setPos(own.add(dir.scale(6.0)));
		missile.setDeltaMovement(dir.scale(3.0));
		BvrShotWindow.lookAlong(missile, dir);
		CompoundTag nbt = missile.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		nbt.putLong("ai_target_ship", targetId);
		nbt.putLong("target_ship", targetId);
		if (close) {
			AamKind.IR_FOX2.tag(missile);
			nbt.putBoolean(BvrBioBurst.TAG, true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, 0.0F);
		} else {
			nbt.putInt("ai_missile_mode", AiMissileKind.FAR2.id());
			AamKind.ARH_FOX3_FAR.tag(missile);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, BvrAirShot.he(id));
		}
		nbt.putString("radaraddon_guidance", "PROPORTIONAL");
		nbt.putBoolean("radaraddon_guided", true);
		nbt.putBoolean("radaraddon_owns_steering", true);
		nbt.putBoolean("锁定模式", true);
		nbt.putBoolean("坐标模式", false);
		nbt.putInt(BreadMissileVsSafety.NBT_ARM_TICKS, close ? 8 : 12);
		nbt.putDouble("target_x", target.x);
		nbt.putDouble("target_y", target.y);
		nbt.putDouble("target_z", target.z);
		nbt.putDouble("x_target", target.x);
		nbt.putDouble("y_target", target.y);
		nbt.putDouble("z_target", target.z);
		BlockPos brain = TacSense.brainPos(ship);
		if (brain != null) RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, brain);
		if (close) {
            if (irCue != null) com.yourname.radaraddon.guidance.ir.IrSeekerFlight.cue(missile, irCue);
            else com.yourname.radaraddon.guidance.ir.IrSeekerFlight.searchCue(missile, target);
            nbt.putLong(com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT,
                    com.yourname.radaraddon.guidance.aam.IrLaunchCueService.nextShot());
        }
        if (!sl.addFreshEntity(missile)) return false;
        if (!close) MissileGuidanceSystem.register(missile, targetId);
        else com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("[ai-fox2-launch] own={} target={} missile={} range={} handoff={}",
                myId, targetId, missile.getUUID(), Math.round(own.distanceTo(target)), irCue == null ? "SEARCH" : "CAPTURE");
		return true;
	}

	/** One gun tick at the lead point; returns rounds spawned (the gun keeps its own bursts and cool-down). */
	static int gun(AiNoseGun gun, ServerLevel sl, Object ship, long myId, Vec3 aim) {
		gun.virtual(true);
		return aim == null ? 0 : gun.fireCounted(sl, ship, myId, aim.x, aim.y, aim.z, 0.97);
	}

	/** Four decoy clouds thrown sideways and up behind the nose. */
	static void flares(ServerLevel sl, Object ship, long myId, Vec3 own, Vec3 nose) {
		if (own == null) return;
		if (nose == null) nose = new Vec3(0, 0, 1);
		double nh = Math.hypot(nose.x, nose.z);
		double nx = nh < 1.0e-4 ? 0.0 : nose.x / nh, nz = nh < 1.0e-4 ? 1.0 : nose.z / nh;
		Vec3 right = new Vec3(-nz, 0.0, nx);
		Vec3 sv = VS2ReflectionHelper.getShipVelocity(ship);
		if (sv == null) sv = Vec3.ZERO;
		for (int i = 0; i < 4; i++) {
			double side = i < 2 ? -1.0 : 1.0, lat = side * (3.5 + (i % 2) * 2.2);
			Vec3 at = own.add(right.scale(lat)).add(-nx * 1.6, 0.4 + (i % 2) * 0.6, -nz * 1.6);
			Vec3 kick = right.scale(side * 2.4).add(-nx * 0.5, 1.1, -nz * 0.5);
			Vec3 vel = sv.scale(1.0 / 20.0).add(DecoyCloudIndex.shootVel(sl, kick, 2.4f, 6.0f));
			DecoyCloudIndex.spawn(sl, at, vel, CountermeasureCloud.TYPE_BOTH, myId);
			sl.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 3, 0.4, 0.3, 0.4, 0.08);
			sl.sendParticles(MianbaosModernwarfareModParticleTypes.SPARK.get(), at.x, at.y, at.z, 2, 0.3, 0.3, 0.3, 0.12);
		}
		sl.playSound(null, own.x, own.y, own.z, MianbaosModernwarfareModSounds.COUNTERMEASURE_LAUNCHER.get(), SoundSource.BLOCKS, 4.5F, 0.85F);
	}
}
