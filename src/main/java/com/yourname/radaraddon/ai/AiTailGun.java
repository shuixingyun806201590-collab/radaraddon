package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * 尾炮：飞机屁股 200 格内有敌方 VS 船就打 CBC 高爆+穿甲机炮弹。
 * 450 发/分，点射 3 秒、冷却 5 秒。顶层类，勿写内部 record。
 */
public final class AiTailGun {

	public static final double RANGE = 200.0;
	public static final int BURST_TICKS = 60;
	public static final int COOL_TICKS = 100;
	public static final float RPM = 450.0f;
	private static final float SHOTS_PER_TICK = RPM / 60.0f / 20.0f;
	private static final float MUZZLE = 14.0f;
	private static final float SPREAD = 0.55f;
	private static final int LIFE = 80;
	private static final ResourceLocation AP_ID = new ResourceLocation("createbigcannons", "ap_autocannon");
	private static final ResourceLocation FLAK_ID = new ResourceLocation("createbigcannons", "flak_autocannon");
	private static final ResourceLocation SOUND_CBC = new ResourceLocation("createbigcannons", "fire_autocannon");
	private static final ResourceLocation SOUND_OURS = new ResourceLocation("radaraddon", "auto_cannon_fire");

	private int burstLeft;
	private int coolLeft;
	private float acc;
	/** AiWeaponMode.legacyVirtual, set by the pilot each tick: spawned AP+flak rounds as before 10-18, else the real mounts. */
	private boolean virtual;

	public void virtual(boolean on) {
		virtual = on;
	}

	public void tick(ServerLevel sl, Object ship, BlockPos worldPosition, long myId) {
		tick(sl, ship, worldPosition, myId, RANGE, BURST_TICKS, COOL_TICKS);
	}

	public void tick(ServerLevel sl, Object ship, BlockPos worldPosition, long myId,
			double range, int burstTicks, int coolTicks) {
		tickTarget(sl, ship, worldPosition, myId, range, burstTicks, coolTicks, 0L);
	}

	/** V2 uses the arbitrated target; zero retains the legacy independent search. */
	public void tickTarget(ServerLevel sl, Object ship, BlockPos worldPosition, long myId,
			double range, int burstTicks, int coolTicks, long assignedTarget) {
		spawned = 0;
		if (sl == null || ship == null || myId == 0L) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		double useRange = range > 1.0 ? range : RANGE;
		int useBurst = burstTicks > 0 ? burstTicks : BURST_TICKS;
		int useCool = coolTicks > 0 ? coolTicks : COOL_TICKS;
		if (coolLeft > 0) {
			coolLeft--;
			return;
		}
		Vec3 center = VS2ReflectionHelper.getShipPos(ship);
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (center == null || nose == null || nose.lengthSqr() < 1.0e-8) {
			return;
		}
		nose = nose.normalize();
		AABB box = VS2ReflectionHelper.getShipAABB(ship);
		double half = 8.0;
		if (box != null) {
			half = Math.abs(nose.x) * box.getXsize() * 0.5
					+ Math.abs(nose.y) * box.getYsize() * 0.5
					+ Math.abs(nose.z) * box.getZsize() * 0.5;
			if (half < 4.0) {
				half = 4.0;
			}
		}
		Vec3 tail = center.add(nose.scale(-half));
		Vec3 ownVel = Vec3.ZERO;
		var self = VsShipCache.get(sl, myId);
		if (self.isPresent() && self.get().vel() != null) {
			ownVel = self.get().vel();
		}
		long tgt = 0L;
		double tx = 0.0;
		double ty = 0.0;
		double tz = 0.0;
		double best = useRange + 1.0;
		for (VsShipCache.CachedShip other : VsShipCache.all(sl)) {
			if (other != null && assignedTarget > 0 && other.id() != assignedTarget) continue;
			if (other == null || other.id() == myId) {
				continue;
			}
			if (IffRegistry.isFriend(sl, myId, other.id())) {
				continue;
			}
			if (TaovAllyIff.isSameTeamOrAlly(sl, myId, other.id())) {
				continue;
			}
			Vec3 pos = other.pos();
			if (pos == null) {
				continue;
			}
			double dx = pos.x - tail.x;
			double dy = pos.y - tail.y;
			double dz = pos.z - tail.z;
			double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dist > useRange || dist < 4.0) {
				continue;
			}
			double fromC = (pos.x - center.x) * nose.x
					+ (pos.y - center.y) * nose.y
					+ (pos.z - center.z) * nose.z;
			if (fromC >= 0.0) {
				continue;
			}
			if (dist < best) {
				best = dist;
				tgt = other.id();
				tx = pos.x;
				ty = pos.y;
				tz = pos.z;
				Vec3 tv = other.vel() == null ? Vec3.ZERO : other.vel();
				double rvx = tv.x - ownVel.x;
				double rvy = tv.y - ownVel.y;
				double rvz = tv.z - ownVel.z;
				double tSec = dist / (MUZZLE * 20.0);
				if (tSec > 1.5) {
					tSec = 1.5;
				}
				tx += rvx * tSec;
				ty += rvy * tSec;
				tz += rvz * tSec;
			}
		}
		if (tgt == 0L) {
			burstLeft = 0;
			acc = 0.0f;
			return;
		}
		if (burstLeft <= 0) {
			burstLeft = useBurst;
			acc = 1.0f;
		}
		acc += SHOTS_PER_TICK;
		Vec3 rear = nose.scale(-1.0);
		Vec3 spawn = tail.add(rear.scale(2.5));
		if (box != null) {
			AABB own = box.inflate(1.0);
			for (int i = 0; i < 24 && own.contains(spawn); i++) {
				spawn = spawn.add(rear.scale(1.2));
			}
		}
		int beforeBurst = spawned;
		while (acc >= 1.0f && burstLeft > 0) {
			acc -= 1.0f;
			if (virtual) {
			boolean ap = spawnRound(sl, spawn, tx, ty, tz, myId, true);
			boolean flak = spawnRound(sl, spawn, tx, ty, tz, myId, false);
			if (ap) spawned++;
			if (flak) spawned++;
			if (ap || flak) {
				playSound(sl, spawn);
			}
			} else {
            spawned += com.yourname.radaraddon.deadlystrike.DsMountedGuns.fire(sl, ship, myId, new Vec3(tx, ty, tz));
			}
		}
		com.yourname.radaraddon.debug.AirCombatProbe.aircraftRounds(true,spawned-beforeBurst);
		burstLeft--;
		if (burstLeft <= 0) {
			coolLeft = useCool;
			acc = 0.0f;
		}
	}

	private int spawned;

	public int takeSpawned() {
		int n = spawned;
		spawned = 0;
		return n;
	}


	/** Before 10-18 (8eb16ce7^ spawnRound, verbatim). */
	private static boolean spawnRound(ServerLevel sl, Vec3 spawn, double tx, double ty, double tz,
			long myId, boolean ap) {
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ap ? AP_ID : FLAK_ID);
		if (type == null) {
			return false;
		}
		Entity e = type.create(sl);
		if (e == null) {
			return false;
		}
		double dx = tx - spawn.x;
		double dy = ty - spawn.y;
		double dz = tz - spawn.z;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-4) {
			return false;
		}
		dx /= len;
		dy /= len;
		dz /= len;
		e.setPos(spawn.x, spawn.y, spawn.z);
		e.getPersistentData().putLong("radaraddon_host_ship", myId);
		if (e instanceof AbstractAutocannonProjectile auto) {
			auto.setLifetime(LIFE);
			auto.setTracer(true);
			auto.shoot(dx, dy, dz, MUZZLE, SPREAD);
		} else if (e instanceof Projectile p) {
			p.shoot(dx, dy, dz, MUZZLE, SPREAD);
		} else {
			e.setDeltaMovement(dx * MUZZLE, dy * MUZZLE, dz * MUZZLE);
		}
		return sl.addFreshEntity(e);
	}

	private static void playSound(ServerLevel sl, Vec3 at) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(SOUND_CBC);
		if (sound == null) {
			sound = ForgeRegistries.SOUND_EVENTS.getValue(SOUND_OURS);
		}
		if (sound == null) {
			return;
		}
		float pitch = 0.9f + sl.random.nextFloat() * 0.25f;
		sl.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 2.4f, pitch);
	}

}
