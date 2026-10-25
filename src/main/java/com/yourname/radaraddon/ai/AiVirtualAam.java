package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnLease;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnTrace;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The noxes fighters' "virtual racks" (user 10-25: "那个 4 个挂架是装饰，其发射导弹并不看挂架，是 AI 的虚空挂架"): the air-to-air
 * missile is spawned ahead of the radar along the launch line and counted against the pilot's own magazine, as FighterAirPilot did
 * before 8eb16ce7 (which made every launch take a round from a physical rack; the noxes' racks are decoration). The body is that
 * pre-8eb16ce7 launch, moved here unchanged except for the debug probe (the lock-mode key keeps its old spelling). Top-level class.
 */
public final class AiVirtualAam {
	private AiVirtualAam() {}

	/**
	 * Fighters flying a virtual magazine: TAOV AI blueprints of the noxes family (the name TAOV carries on the hull now), not campaign
	 * units, whose fighters keep physical racks.
	 */
	public static boolean flies(ServerLevel sl, Object ship) {
		if (sl == null || ship == null) return false;
		String name = AiInfoName.of(ship);
		if (name.isEmpty() || !name.toLowerCase(java.util.Locale.ROOT).contains("noxes")) return false;
		return !com.yourname.radaraddon.campaign.CampaignBodies.member(sl, VS2ReflectionHelper.getShipId(ship));
	}

	/** Spawns one missile; false when it could not be (the round is then not spent). */
	public static boolean launch(ServerLevel sl, BlockPos worldPosition, Object ship, Vec3 radarPos, Vec3 targetPos, Vec3 nose,
			long targetShipId, boolean close, boolean fox2, boolean bvr, DsLearnLease lease) {
		boolean guided = fox2 || (bvr && !close);
		ResourceLocation id = close ? BvrAirShot.CLOSE : BvrAirShot.FAR;
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
		if (type == null) return false;
		Entity missile = type.create(sl);
		if (missile == null) return false;
		Vec3 dir;
		if (fox2 && nose != null && nose.lengthSqr() > 1.0e-8) {
			dir = nose.normalize();
		} else {
			dir = BvrShotWindow.launchDir(radarPos, targetPos);
		}
		if (dir == null || dir.lengthSqr() < 1.0e-8) {
			dir = BvrShotWindow.launchDir(radarPos, targetPos);
		} else {
			dir = dir.normalize();
		}
		if (dir == null) return false;
		missile.setPos(radarPos.add(dir.scale(6.0)));
		missile.setDeltaMovement(dir.scale(3.0));
		BvrShotWindow.lookAlong(missile, dir);
		CompoundTag nbt = missile.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		if (targetShipId != 0L) {
			nbt.putLong("ai_target_ship", targetShipId);
			nbt.putLong("target_ship", targetShipId);
		}
		if (!close) {
			nbt.putInt("ai_missile_mode", AiMissileKind.FAR2.id());
			AamKind.ARH_FOX3_FAR.tag(missile);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, BvrAirShot.he(id));
		} else {
			AamKind.IR_FOX2.tag(missile);
			nbt.putBoolean(BvrBioBurst.TAG, true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, 0.0F);
		}
		nbt.putString("radaraddon_guidance", "PROPORTIONAL");
		if (guided) {
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_owns_steering", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
			nbt.putInt(BreadMissileVsSafety.NBT_ARM_TICKS, fox2 ? 8 : 12);
		} else {
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);
		}
		nbt.putDouble("target_x", targetPos.x);
		nbt.putDouble("target_y", targetPos.y);
		nbt.putDouble("target_z", targetPos.z);
		nbt.putDouble("x_target", targetPos.x);
		nbt.putDouble("y_target", targetPos.y);
		nbt.putDouble("z_target", targetPos.z);
		RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, worldPosition);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		String guide = close ? DsLearnGuide.IR : (guided ? DsLearnGuide.ARH : DsLearnGuide.GPS);
		long shot = DsLearnGuide.reserve(lease, sl.getGameTime(), guide, Math.max(0L, targetShipId), "fighter-aam", myId, radarPos.distanceTo(targetPos));
		if (!sl.addFreshEntity(missile)) {
			DsLearnGuide.abandon(shot);
			return false;
		}
		if (shot > 0L && DsLearnGuide.confirm(shot, missile.getUUID())) {
			com.yourname.radaraddon.deadlystrike.DsLearnHits.stamp(missile, shot);
		}
		if (guided && targetShipId != 0L) {
			var owned = DsLearnTrace.of(lease);
			int generation = owned == null ? 0 : owned.generation;
			if (shot <= 0L || DsLearnGuide.support(shot, guide, Math.max(0L, targetShipId), myId, generation, sl.getGameTime())) {
				MissileGuidanceSystem.register(missile, targetShipId);
			}
			nbt.putLong("ai_target_ship", targetShipId);
			nbt.putLong("target_ship", targetShipId);
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_owns_steering", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", true);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", false);
		}
		return true;
	}
}
