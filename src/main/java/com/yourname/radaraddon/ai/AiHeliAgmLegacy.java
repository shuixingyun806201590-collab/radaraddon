package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 直升机激光制导弹：{@code radaraddon:laser_guided_missile} / {@code missiletanshe}。
 * 16 发；一次 2 发间隔 1 秒，然后冷却 8 秒。顶层类，勿写内部类型。
 */
// Before 10-18: AiHeliAgm as it was at 8eb16ce7^ (verbatim; only the class name differs), for AI on its own virtual weapons
// (AiWeaponMode.legacyVirtual, user 10-25). FighterAirPilot picks this or AiHeliAgm each tick.
public final class AiHeliAgmLegacy {

	public static final int ROUNDS = 16;
	public static final int SALVO = 2;
	public static final int GAP_TICKS = 20;
	public static final int COOL_TICKS = 160;
	public static final double MIN_HORIZ = 220.0;
	public static final double MAX_HORIZ = 900.0;
	private static final ResourceLocation SOUND = new ResourceLocation("radaraddon", "missile_launcher");

	private int left = ROUNDS;
	private int salvoLeft;
	private int gapLeft;
	private int coolLeft;

	public void reset() {
		left = ROUNDS;
		salvoLeft = 0;
		gapLeft = 0;
		coolLeft = 0;
	}

	public int ammo() {
		return left;
	}

	public boolean tick(ServerLevel sl, Object ship, BlockPos worldPosition, long myId, long tgtId,
			double tx, double ty, double tz) {
		if (sl == null || tgtId == 0L || left <= 0) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		if (coolLeft > 0) {
			coolLeft--;
			return false;
		}
		if (gapLeft > 0) {
			gapLeft--;
			return false;
		}
		if (salvoLeft <= 0) {
			salvoLeft = SALVO;
		}
		if (!spawn(sl, ship, worldPosition, myId, tgtId, tx, ty, tz)) {
			return false;
		}
		left--;
		salvoLeft--;
		if (salvoLeft > 0 && left > 0) {
			gapLeft = GAP_TICKS;
		} else {
			salvoLeft = 0;
			coolLeft = COOL_TICKS;
		}
		return true;
	}

	private static boolean spawn(ServerLevel sl, Object ship, BlockPos worldPosition, long myId, long tgtId,
			double tx, double ty, double tz) {
		Vec3 center = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		if (center == null && worldPosition != null) {
			center = new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
		}
		if (center == null) {
			return false;
		}
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null || nose.lengthSqr() < 1.0e-8) {
			nose = new Vec3(0.0, 0.0, 1.0);
		} else {
			nose = nose.normalize();
		}
		double hx = tx - center.x;
		double hz = tz - center.z;
		double horiz = Math.hypot(hx, hz);
		double nh = Math.hypot(nose.x, nose.z);
		if (horiz > 1.0 && nh > 1.0e-4) {
			double dot = (nose.x * hx + nose.z * hz) / (nh * horiz);
			if (dot < 0.0) {
				return false;
			}
		}
		double along = 10.0;
		AABB box = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		if (box != null) {
			along = Math.abs(nose.x) * box.getXsize() * 0.5
					+ Math.abs(nose.y) * box.getYsize() * 0.5
					+ Math.abs(nose.z) * box.getZsize() * 0.5
					+ 8.0;
		}
		Vec3 spawn = VS2ReflectionHelper.ejectOutsideShipWorld(sl, center.add(nose.scale(along)), nose);
		if (spawn == null) {
			spawn = center.add(nose.scale(along));
		} else {
			spawn = spawn.add(nose.scale(2.0));
		}
		double dx = tx - spawn.x;
		double dy = ty - spawn.y;
		double dz = tz - spawn.z;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-3) {
			return false;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		if (dy < -0.35) {
			dy = -0.35;
			double h = Math.hypot(dx, dz);
			if (h > 1.0e-4) {
				double s = Math.sqrt(Math.max(1.0e-6, 1.0 - dy * dy)) / h;
				dx *= s;
				dz *= s;
			}
		}
		DsLaunchContext.begin(tgtId, false);
		try {
			Projectile missile = McreatorArrow.of(
					new MissiletansheEntity(MianbaosModernwarfareModEntities.MISSILETANSHE.get(), sl), 20, 5);
			missile.setPos(spawn.x, spawn.y, spawn.z);
			missile.shoot(dx, dy, dz, 2.8f, 0.0f);
			BvrShotWindow.lookAlong(missile, new Vec3(dx, dy, dz));
			if (missile instanceof AbstractArrow arrow) {
				arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
				arrow.setNoGravity(true);
			}
			CompoundTag nbt = missile.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putLong("ai_target_ship", tgtId);
			nbt.putLong("target_ship", tgtId);
			if (myId != 0L) {
				nbt.putLong("radaraddon_host_ship", myId);
			}
			nbt.putString("radaraddon_guidance", "PROPORTIONAL");
			nbt.putBoolean("radaraddon_guided", true);
			nbt.putBoolean("radaraddon_gps_only", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.AGM1_POWER);
			nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0D", false);
			nbt.putDouble("target_x", tx);
			nbt.putDouble("target_y", ty);
			nbt.putDouble("target_z", tz);
			nbt.putDouble("x_target", tx);
			nbt.putDouble("y_target", ty);
			nbt.putDouble("z_target", tz);
			RackVsLaunch.stampShipVelocityBeforeSpawn(missile, sl, worldPosition);
			sl.addFreshEntity(missile);
			missile.setDeltaMovement(dx * 2.8, dy * 2.8, dz * 2.8);
			DsLaunchContext.stampIfPending(missile);
			PendingPgBind.onSpawned(missile);
			MissileGuidanceSystem.register(missile, tgtId);
			play(sl, spawn);
			return true;
		} catch (Throwable ignored) {
			return false;
		} finally {
			DsLaunchContext.end();
		}
	}

	private static void play(ServerLevel sl, Vec3 at) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(SOUND);
		if (sound == null || at == null) {
			return;
		}
		sl.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 4.5f, 0.85f);
	}
}
