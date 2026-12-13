package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Built-frame aim and the same point carried by a turret and a ship. */
public final class BreadHmgAim {
	private BreadHmgAim() {}

	public static double[] muzzleBuilt(float facingYaw, double aimYaw, double aimPitch) {
		return BreadHmgRules.muzzleBuilt(facingYaw, aimYaw, aimPitch);
	}

	/** Shared model index for the three original guns and their six low/high supports. */
	public static int kind(Level level, BlockPos pos) {
		var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(BreadHmgAccess.state(level,pos).getBlock());
		String path = key == null ? "" : key.getPath();
		return BreadHmgRules.kind(path);
	}

	public static Vec3[] pose(Level level, BlockPos pos, Direction facing, double aimYaw, double aimPitch) {
		double[] local = BreadHmgRules.muzzleBuilt(kind(level, pos), facing.toYRot(), aimYaw, aimPitch);
		Vec3 muzzle = new Vec3(pos.getX() + 0.5 + local[0], pos.getY() + local[1], pos.getZ() + 0.5 + local[2]);
		double[] d = BreadHmgRules.dir(facing.toYRot(), aimYaw, aimPitch);
		Vec3 dir = new Vec3(d[0], d[1], d[2]);
		muzzle = toWorld(level, pos, muzzle);
		dir = worldDir(level, pos, dir);
		return new Vec3[] { muzzle, dir };
	}

	public static Vec3 toWorld(Level level, BlockPos pos, Vec3 built) {
		var mounted = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.current(level);
		if (mounted != null) return mounted.point(built);
		Vec3 at = TurretFrames.point(level, pos, built, 1.0F);
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		if (ship == null) return at;
		Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(ship, at.x, at.y, at.z);
		return world == null ? at : world;
	}

	public static Vec3 toBuilt(Level level, BlockPos pos, Vec3 worldDir) {
		if (worldDir == null) return Vec3.ZERO;
		var mounted = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.current(level);
		if (mounted != null) return mounted.directionToBuilt(worldDir);
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		Vec3 dir = worldDir;
		if (ship != null) {
			Vec3 at = Vec3.atCenterOf(pos);
			Vec3 a = VS2ReflectionHelper.worldPosToShipyard(ship, at.x, at.y, at.z);
			Vec3 b = VS2ReflectionHelper.worldPosToShipyard(ship, at.x + worldDir.x, at.y + worldDir.y, at.z + worldDir.z);
			if (a != null && b != null) dir = b.subtract(a);
		}
		Vec3 built = TurretFrames.directionToBuilt(level, pos, dir, 1.0F);
		return built == null ? dir : built;
	}

	public static Vec3 worldDir(Level level, BlockPos pos, Vec3 builtDir) {
		var mounted = com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.current(level);
		if (mounted != null) return mounted.direction(builtDir);
		Vec3 turned = TurretFrames.direction(level, pos, builtDir, 1.0F);
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		if (ship == null) return turned;
		Vec3 world = VS2ReflectionHelper.transformDirectionToWorld(ship, turned);
		return world == null || world.lengthSqr() < 1.0E-8 ? turned : world.normalize();
	}

	public static boolean carriedOrShip(Level level, BlockPos pos) {
		return com.yourname.radaraddon.contraption.weapon.ContraptionWeapons.current(level) != null || TurretFrames.live(level, pos) || VS2ReflectionHelper.getShipManagingPos(level, pos) != null;
	}
}
