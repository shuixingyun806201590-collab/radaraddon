package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.WariumBlastFxPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Conventional blast: S2C FX only (no fragment entities). Damage + capped knockback are math on nearby livings.
 */
public final class WariumBlastFx {

	private WariumBlastFx() {}

	public static void trigger(Level level, double x, double y, double z, float power, double range) {
		trigger(level, x, y, z, power, range, true);
	}

	public static void trigger(Level level, double x, double y, double z, float power, double range,
			boolean playAudio) {
		if (!(level instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		float p = Mth.clamp(power, 4.0F, 36.0F);
		hurtNearby(sl, x, y, z, p);
		MinecraftServer server = sl.getServer();
		if (server != null) {
			int when = server.getTickCount() + 1;
			server.tell(new TickTask(when, new WariumBlastKnock(sl, x, y, z, p)));
		}
		sendFx(sl, x, y, z, p, range, playAudio);
	}

	/** 只发客户端冲击环/破片特效：不伤人、不击退、不破块。 */
	public static void sendFx(ServerLevel sl, double x, double y, double z, float power, double range) {
		sendFx(sl, x, y, z, power, range, true);
	}

	public static void sendFx(ServerLevel sl, double x, double y, double z, float power, double range,
			boolean playAudio) {
		WariumBlastFxPacket pkt = new WariumBlastFxPacket(x, y, z, Mth.clamp(power, 4.0F, 36.0F), playAudio);
		double r2 = range * range;
		Vec3 at = new Vec3(x, y, z);
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(at) > r2) continue;
			RadarAddonNetwork.sendToClient(player, pkt);
		}
	}

	/** Shrapnel: extra hurt, falloff with distance. No arrows. */
	private static void hurtNearby(ServerLevel sl, double x, double y, double z, float power) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		double radius = 5.0 + power * 0.22;
		float dmgMax = 2.4F + power * 0.28F;
		AABB box = new AABB(x, y, z, x, y, z).inflate(radius);
		Vec3 at = new Vec3(x, y, z);
		for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box)) {
			if (!canAffect(e)) continue;
			double dist = e.position().distanceTo(at);
			if (dist > radius) continue;
			double falloff = 1.0 - dist / radius;
			falloff *= falloff;
			float dmg = (float) (dmgMax * falloff);
			if (dmg < 0.6F) continue;
			e.hurt(sl.damageSources().explosion(null), dmg);
		}
		for (com.yourname.radaraddon.wingman.LoyalWingmanEntity wm : sl.getEntitiesOfClass(
				com.yourname.radaraddon.wingman.LoyalWingmanEntity.class, box)) {
			if (wm == null || !wm.isAlive() || wm.isCrashing()) continue;
			double dist = wm.position().distanceTo(at);
			if (dist > radius) continue;
			double falloff = 1.0 - dist / radius;
			falloff *= falloff;
			float dmg = (float) (dmgMax * falloff);
			if (dmg < 0.6F) continue;
			wm.hurt(sl.damageSources().explosion(null), dmg);
		}
	}

	/**
	 * After vanilla explode knockback: cap so nobody is thrown 7–8 blocks,
	 * then add a modest shockwave if they barely moved.
	 */
	static void knockNearby(ServerLevel sl, double x, double y, double z, float power) {
		if (sl.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		if (!sl.isLoaded(BlockPos.containing(x, y, z))) return;
		double radius = 5.5 + power * 0.24;
		double kbWant = 0.32 + power * 0.012;
		double horizCap = 0.52;
		AABB box = new AABB(x, y, z, x, y, z).inflate(radius);
		Vec3 at = new Vec3(x, y, z);
		for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box)) {
			if (!canAffect(e)) continue;
			Vec3 pos = e.position();
			double dist = pos.distanceTo(at);
			if (dist > radius) continue;
			double falloff = 1.0 - dist / radius;
			Vec3 away = pos.subtract(at);
			if (away.lengthSqr() < 1.0E-6) {
				away = new Vec3(0.0, 0.25, 0.0);
			} else {
				away = away.normalize();
			}
			Vec3 v = e.getDeltaMovement();
			double horiz = Math.hypot(v.x, v.z);
			if (horiz > horizCap) {
				double s = horizCap / horiz;
				v = new Vec3(v.x * s, Math.min(v.y, 0.30), v.z * s);
			} else {
				double push = kbWant * falloff;
				if (horiz < push * 0.45) {
					v = v.add(away.x * push, Math.min(0.22, 0.10 + push * 0.18), away.z * push);
					horiz = Math.hypot(v.x, v.z);
					if (horiz > horizCap) {
						double s = horizCap / horiz;
						v = new Vec3(v.x * s, Math.min(v.y, 0.30), v.z * s);
					}
				}
			}
			e.setDeltaMovement(v);
			e.hurtMarked = true;
		}
	}

	private static boolean canAffect(Entity e) {
		if (!(e instanceof LivingEntity liv) || !liv.isAlive() || liv.isRemoved()) return false;
		if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
		return true;
	}
}
