package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

import java.util.ArrayList;
import java.util.List;

/**
 * 直升机机枪：从船上每门 {@code taov_core:gun} 朝目标船体盒扫射（横扫+竖扫）。
 * CBC 机炮重力约 -0.025/tick，抬高按 4 而不是战斗机那套 10。
 * 顶层类，勿写内部 record。
 */
// Before 10-18: AiHeliGun as it was at 8eb16ce7^ (verbatim; only the class name differs), for AI on its own virtual weapons
// (AiWeaponMode.legacyVirtual, user 10-25). FighterAirPilot picks this or AiHeliGun each tick.
public final class AiHeliGunLegacy {

	public static final float MUZZLE = 16.0f;
	public static final double MUZZLE_MPS = MUZZLE * 20.0;
	/** CBC autocannon gravity -0.025/tick → 0.5·0.025·20²≈5；略低，俯视打进船体。 */
	public static final double DROP_K = 4.0;
	public static final double TOF_MAX = 1.8;
	public static final double FIRE_HORIZ = 520.0;
	public static final int BURST_TICKS = 60;
	public static final int COOL_TICKS = 80;
	public static final float RPM = 450.0f;
	private static final int IDLE_FLUSH = 10;
	private static final float SHOTS_PER_TICK = RPM / 60.0f / 20.0f;
	private static final float SPREAD = 0.18f;
	private static final int LIFE = 90;
	private static final int SCAN_TTL = 40;
	private static final ResourceLocation AP_ID = new ResourceLocation("createbigcannons", "ap_autocannon");
	private static final ResourceLocation FLAK_ID = new ResourceLocation("createbigcannons", "flak_autocannon");
	private static final ResourceLocation SOUND_CBC = new ResourceLocation("createbigcannons", "fire_autocannon");
	private static final ResourceLocation GUN_ID = new ResourceLocation("taov_core", "gun");

	private int burstLeft;
	private int coolLeft;
	private float acc;
	private int idleTicks;
	private int scanLeft;
	private int sweep;
	private final List<BlockPos> muzzles = new ArrayList<>();

	public void rest() {
		idleTicks++;
		if (coolLeft > 0) {
			coolLeft--;
		}
		if (idleTicks >= IDLE_FLUSH && burstLeft > 0) {
			burstLeft = 0;
			acc = 0.0f;
		}
	}

	public void tick(ServerLevel sl, Object ship, long myId, Object tgtShip, Vec3 tgtVel,
			double fx, double fy, double fz) {
		spawned = 0;
		if (sl == null || ship == null || myId == 0L) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		idleTicks = 0;
		if (coolLeft > 0) {
			coolLeft--;
			return;
		}
		refreshMuzzles(sl, ship);
		if (muzzles.isEmpty()) {
			return;
		}
		if (burstLeft <= 0) {
			burstLeft = BURST_TICKS;
			acc = 1.0f;
		}
		acc += SHOTS_PER_TICK;
		boolean any = false;
		while (acc >= 1.0f && burstLeft > 0) {
			acc -= 1.0f;
			Vec3 tgt = hullPoint(tgtShip, fx, fy, fz);
			sweep++;
			for (int i = 0; i < muzzles.size(); i++) {
				BlockPos yard = muzzles.get(i);
				Vec3 spawn = VS2ReflectionHelper.shipyardPosToWorld(ship,
						yard.getX() + 0.5, yard.getY() + 0.5, yard.getZ() + 0.5);
				if (spawn == null) {
					continue;
				}
				Vec3 aim = intercept(spawn, tgt, tgtVel);
				Vec3 dir = aim.subtract(spawn);
				if (dir.lengthSqr() < 1.0e-6) {
					continue;
				}
				double noseDot = forwardDot(ship, dir);
				if (noseDot < 0.0) {
					continue;
				}
				boolean ap = spawnAlong(sl, spawn, dir, myId, true);
				boolean flak = spawnAlong(sl, spawn, dir, myId, false);
				if (ap || flak) {
					any = true;
					playSound(sl, spawn);
				}
			}
		}
		burstLeft--;
		if (burstLeft <= 0) {
			coolLeft = COOL_TICKS;
			acc = 0.0f;
		}
		if (!any) {
			return;
		}
	}

	public int gunCount() {
		return muzzles.size();
	}

	private void refreshMuzzles(ServerLevel sl, Object ship) {
		if (scanLeft > 0) {
			scanLeft--;
			return;
		}
		scanLeft = SCAN_TTL;
		List<BlockPos> prev = new ArrayList<>(muzzles);
		muzzles.clear();
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard == null) {
			if (!prev.isEmpty()) {
				muzzles.addAll(prev);
			}
			return;
		}
		ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
		if (yardLevel == null) {
			yardLevel = sl;
		}
		ExistingBlockEntities.forEachBox(yardLevel,
				(int) Math.floor(yard.minX), (int) Math.floor(yard.minY), (int) Math.floor(yard.minZ),
				(int) Math.ceil(yard.maxX), (int) Math.ceil(yard.maxY), (int) Math.ceil(yard.maxZ),
				be -> {
					if (be == null || muzzles.size() >= 8) {
						return;
					}
					if (isTaovGun(be)) {
						muzzles.add(be.getBlockPos().immutable());
					}
				});
		int found = muzzles.size();
		if (found == 0 && !prev.isEmpty()) {
			muzzles.addAll(prev);
		}
	}

	private Vec3 hullPoint(Object him, double fx, double fy, double fz) {
		AABB box = him == null ? null : VS2ReflectionHelper.getShipAABB(him);
		double u = Math.sin(sweep * 0.21);
		double v = Math.sin(sweep * 0.33);
		double w = Math.sin(sweep * 0.09);
		if (box == null || !(box.maxY > box.minY + 2.0)) {
			return new Vec3(fx + u * 8.0, fy + w * 3.0, fz + v * 6.0);
		}
		double cx = (box.minX + box.maxX) * 0.5;
		double cz = (box.minZ + box.maxZ) * 0.5;
		double spanX = box.maxX - box.minX;
		double spanZ = box.maxZ - box.minZ;
		double spanY = box.maxY - box.minY;
		double halfL = Math.min(Math.max(spanX, spanZ) * 0.38, 40.0);
		double halfB = Math.min(Math.min(spanX, spanZ) * 0.30, 8.0);
		double yLo = box.minY + 3.0;
		double yHi = box.minY + Math.min(14.0, spanY * 0.48);
		if (yHi > box.maxY - 4.0) {
			yHi = box.maxY - 4.0;
		}
		if (yHi < yLo + 2.0) {
			yHi = yLo + 2.0;
		}
		Vec3 fwd = him == null ? null : VS2ReflectionHelper.getShipForward(him);
		if (fwd == null) {
			fwd = new Vec3(1.0, 0.0, 0.0);
		}
		double fh = Math.hypot(fwd.x, fwd.z);
		double fxn;
		double fzn;
		if (fh < 1.0e-4) {
			fxn = 1.0;
			fzn = 0.0;
		} else {
			fxn = fwd.x / fh;
			fzn = fwd.z / fh;
		}
		double rx = -fzn;
		double rz = fxn;
		double ax = cx + fxn * u * halfL + rx * v * halfB;
		double az = cz + fzn * u * halfL + rz * v * halfB;
		double ay = (yLo + yHi) * 0.5 + (yHi - yLo) * 0.5 * w;
		if (ax < box.minX + 1.0) {
			ax = box.minX + 1.0;
		}
		if (ax > box.maxX - 1.0) {
			ax = box.maxX - 1.0;
		}
		if (az < box.minZ + 1.0) {
			az = box.minZ + 1.0;
		}
		if (az > box.maxZ - 1.0) {
			az = box.maxZ - 1.0;
		}
		if (ay < yLo) {
			ay = yLo;
		}
		if (ay > yHi) {
			ay = yHi;
		}
		return new Vec3(ax, ay, az);
	}

	private static double forwardDot(Object ship, Vec3 dir) {
		if (ship == null || dir == null) {
			return 1.0;
		}
		Vec3 nose = VS2ReflectionHelper.getShipNose(ship);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null) {
			return 1.0;
		}
		double nh = Math.hypot(nose.x, nose.z);
		double dh = Math.hypot(dir.x, dir.z);
		if (nh < 1.0e-4 || dh < 1.0e-4) {
			return 1.0;
		}
		return (nose.x * dir.x + nose.z * dir.z) / (nh * dh);
	}

	private static boolean isTaovGun(BlockEntity be) {
		ResourceLocation id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
		return id != null && GUN_ID.getNamespace().equals(id.getNamespace())
				&& GUN_ID.getPath().equals(id.getPath());
	}

	private static Vec3 intercept(Vec3 own, Vec3 tgt, Vec3 tgtVelMps) {
		if (own == null || tgt == null) {
			return tgt;
		}
		Vec3 tv = tgtVelMps == null ? Vec3.ZERO : tgtVelMps;
		double t = own.distanceTo(tgt) / MUZZLE_MPS;
		if (t > TOF_MAX) {
			t = TOF_MAX;
		}
		Vec3 aim = tgt;
		for (int i = 0; i < 3; i++) {
			aim = new Vec3(
					tgt.x + tv.x * t,
					tgt.y + tv.y * t + DROP_K * t * t,
					tgt.z + tv.z * t);
			t = own.distanceTo(aim) / MUZZLE_MPS;
			if (t > TOF_MAX) {
				t = TOF_MAX;
			}
		}
		return aim;
	}

	private int spawned;

	public int takeSpawned() {
		int n = spawned;
		spawned = 0;
		return n;
	}

	private boolean spawnAlong(ServerLevel sl, Vec3 spawn, Vec3 dir, long myId, boolean ap) {
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(ap ? AP_ID : FLAK_ID);
		if (type == null) {
			return false;
		}
		Entity e = type.create(sl);
		if (e == null) {
			return false;
		}
		double len = dir.length();
		if (len < 1.0e-4) {
			return false;
		}
		double dx = dir.x / len;
		double dy = dir.y / len;
		double dz = dir.z / len;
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
		if (!sl.addFreshEntity(e)) return false;
		spawned++;
		return true;
	}

	private static void playSound(ServerLevel sl, Vec3 at) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(SOUND_CBC);
		if (sound == null) {
			return;
		}
		float pitch = 0.85f + sl.random.nextFloat() * 0.3f;
		sl.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, 2.1f, pitch);
	}
}
