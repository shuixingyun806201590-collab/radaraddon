package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * BREAD-HMG-2 (user 11-23, option B): the heavy machine gun fires real CBC autocannon rounds, as the gun pod does (GP-1,
 * {@code rcws/GunPodCbc}). CBC owns flight, blocks and tracer. BreadHmgImpact resolves the first living hit. One
 * voxel check along the line through the launching ship's own hull: if the hull is in the way the shot is refused (no round,
 * no ammunition spent). Stamps the shooter and the host ship like the gun pod. Top-level class.
 */
public final class BreadHmgCbcRound {
	/** CBC entity ids, first one registered wins. */
	static final String[] ROUND_IDS = { "ap_autocannon", "machine_gun_bullet" };
	/** Muzzle speed, blocks / tick (the bread procedure's 8). */
	public static final float SPEED = 8.0F;
	static final float SPREAD = 0.4F;
	static final float INFANTRY_SPREAD = 0.20F;
	/** Ticks a round lives (8 blocks / tick -> about 800 blocks). */
	public static final int LIFE = 100;
	/** The round is made this far in front of the muzzle point. */
	public static final double SPAWN_AHEAD = 0.2;

	public enum Result { FIRED, NO_ROUND, BLOCKED }

	private static boolean warned;

	private BreadHmgCbcRound() {}

	/** One round from {@code from} along {@code dir}; {@code ownShip} 0 on the ground; {@code owner} may be null (redstone). */
	public static Result fire(ServerLevel level, Vec3 from, Vec3 dir, long ownShip, Entity owner) {
        return fire(level,from,dir,ownShip,owner,null,0);
    }

    static Result fire(ServerLevel level, Vec3 from, Vec3 dir, long ownShip, Entity owner,
                       net.minecraft.world.entity.LivingEntity target,long targetShip) {
		if (level == null || from == null || dir == null || dir.lengthSqr() < 1.0E-8) return Result.NO_ROUND;
		if (!VsPhysics.isLiveLevel(level)) return Result.NO_ROUND;
		// A restored block can tick before its ship transform is ready. Wait for world coordinates.
		if (VsPhysics.isShipyardBlock(level, BlockPos.containing(from))) return Result.NO_ROUND;
		Vec3 u = dir.normalize();
		Object ship = ownShip != 0L ? VsPhysics.loadedShipById(level, ownShip) : null;
		if (ownShip != 0L && ship == null) return Result.NO_ROUND;
		if (ship != null && hullInLine(level, ownShip, ship, from, u)) return Result.BLOCKED;
		Entity made = create(level);
		if (!(made instanceof AbstractAutocannonProjectile round)) {
			if (!warned) {
				warned = true;
				MianbaosModernwarfareMod.LOGGER.warn("[hmg] no CBC autocannon round registered ({}); the heavy machine gun cannot fire", String.join(", ", ROUND_IDS));
			}
			return Result.NO_ROUND;
		}
		Vec3 spawn = from.add(u.scale(SPAWN_AHEAD));
		round.setPos(spawn.x, spawn.y, spawn.z);
		round.shoot(u.x, u.y, u.z, SPEED, target!=null && target.distanceToSqr(from)<=24*24 ? INFANTRY_SPREAD : SPREAD);
		if (ship != null) {
			// A depressed barrel can just clear the deck. Check the rolled spread in the ship's frame too.
			if (hullInLine(level,ownShip,ship,spawn,round.getDeltaMovement().normalize())) return Result.BLOCKED;
			Vec3 mps = VsPhysics.pointVelocity(ship, from);
			if (mps != null && Double.isFinite(mps.x) && Double.isFinite(mps.y) && Double.isFinite(mps.z)) {
				round.setDeltaMovement(round.getDeltaMovement().add(mps.scale(1.0 / 20.0)));
			}
		}
		round.setLifetime(LIFE);
		round.setTracer(true);
		if (owner != null) round.setOwner(owner);
		round.getPersistentData().putLong(LaunchIdentity.NBT_HOST_SHIP, ownShip);
		if (target!=null && !com.yourname.radaraddon.limb.StalkerShot.authorize(level,ownShip,round,target))
            return Result.BLOCKED;
        if (!BreadHmgImpact.mark(level,round,ownShip,owner)) return Result.BLOCKED;
        if (targetShip>0 && !com.yourname.radaraddon.limb.StalkerShot.authorizeHull(level,ownShip,round,targetShip))
            return Result.BLOCKED;
        return level.addFreshEntity(round) ? Result.FIRED : Result.NO_ROUND;
	}

	private static Entity create(ServerLevel level) {
		for (String id : ROUND_IDS) {
			ResourceLocation key = new ResourceLocation("createbigcannons", id);
			// containsKey first: the entity registry answers a missing id with its default (pig)
			EntityType<?> type = ForgeRegistries.ENTITY_TYPES.containsKey(key) ? ForgeRegistries.ENTITY_TYPES.getValue(key) : null;
			if (type != null) {
				Entity e = type.create(level);
				if (e != null) return e;
			}
		}
		return null;
	}

	/** Is the launching ship's own hull on the line from the muzzle to where it leaves the ship's box (+1.5)? */
	static boolean hullInLine(ServerLevel level, long ownShip, Object ship, Vec3 from, Vec3 u) {
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		if (box == null) return false;
		double span = BreadHmgRules.exitDistance(box.minX - 1.5, box.minY - 1.5, box.minZ - 1.5, box.maxX + 1.5, box.maxY + 1.5, box.maxZ + 1.5,
				from.x, from.y, from.z, u.x, u.y, u.z);
		if (span <= 0.05) return false;
		WorldShipRayHit hit = WorldShipRayClip.clipShip(level, ownShip, from, from.add(u.scale(span)));
		return hit != null && !hit.miss() && hit.location() != null;
	}
}
