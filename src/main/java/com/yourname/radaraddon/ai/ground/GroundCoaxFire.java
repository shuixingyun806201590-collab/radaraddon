package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.rcws.RcwsFireFx;
import com.yourname.radaraddon.rcws.RcwsGuns;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * GV-21 (user 11-13 "并列机枪加上"): one round of the T-72's coaxial MG, server side - the RCWS machine gun's hitscan
 * ({@link RcwsGuns}: blocks and VS hulls stop it, its own hull skipped, the first living body takes {@code damage}, soft blocks chip,
 * the yellow tracer and the MG sound), fired from beside the main gun's muzzle along the line to the aim point scattered by
 * {@code sigmaDeg}. The town's own soldiers are never struck (they stand in the street the tank shoots down). Top-level; server thread.
 */
public final class GroundCoaxFire {
	/** The MG sits this far to the right of the main gun's bore, a little back from its muzzle (metres). */
	static final double SIDE = 0.6, BACK = 1.5;

	private GroundCoaxFire() {
	}

	/** True when the round went (a live level, a known muzzle). */
	public static boolean fire(ServerLevel level, double[] muzzle, double[] aim, double sigmaDeg, float damage, double range, long ownShip, Random rng) {
		if (level == null || muzzle == null || aim == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		if (!Double.isFinite(muzzle[0] + muzzle[1] + muzzle[2] + aim[0] + aim[1] + aim[2])) return false;
		Vec3 m = new Vec3(muzzle[0], muzzle[1], muzzle[2]), a = new Vec3(aim[0], aim[1], aim[2]);
		Vec3 d = a.subtract(m);
		if (d.lengthSqr() < 1.0) return false;
		d = d.normalize();
		Vec3 right = new Vec3(-d.z, 0.0, d.x);
		if (right.lengthSqr() < 1.0e-6) right = new Vec3(1, 0, 0);
		Vec3 from = m.add(right.normalize().scale(SIDE)).subtract(d.scale(BACK));
		double[] dir = com.yourname.radaraddon.campaign.soldier.SoldierShot.scatter(new double[] {from.x, from.y, from.z}, aim, sigmaDeg, rng);
		Vec3 look = new Vec3(dir[0], dir[1], dir[2]);
		Vec3 to = from.add(look.scale(range));
		WorldShipRayHit hit = WorldShipRayClip.clip(level, from, to, ownShip);
		boolean block = hit != null && hit.kind() != WorldShipRayKind.MISS && hit.location() != null;
		Vec3 end = block ? hit.location() : to;
		List<LivingEntity> living = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(1.0), LivingEntity::isAlive)) {
			if (!(e instanceof SiegeSoldier)) living.add(e);
		}
		Vec3 body = RcwsGuns.strikeLiving(level, from, end, null, null, damage, living);
		Vec3 at = body != null ? body : end;
		RcwsFireFx.machineGun(level, from, look, at, body != null || block);
		level.playSound(null, from.x, from.y, from.z, MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(), SoundSource.HOSTILE, 1.6F, 1.05F);
		if (body == null && block && hit.kind() != WorldShipRayKind.SHIP) RcwsGuns.chipSoft(level, from, hit);
		return true;
	}
}
