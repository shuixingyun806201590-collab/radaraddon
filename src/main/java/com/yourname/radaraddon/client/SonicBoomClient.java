package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * VS 船体加速越过音速时播一次音爆：冲击环一次，随后贴船体从机身后的顶点往外长白烟锥。
 * 滞回：过线立刻播；再播须先掉到复位线以下稳住约 5 秒。
 * 物理 TPS 卡顿造成的速度跳变不播、也不会在卡顿结束后补播。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicBoomClient {

	/** 默认音速触发（m/s）。可用 /sonicboom 改。 */
	public static final double DEFAULT_TRIGGER_MPS = 340.0;
	private static double triggerMps = DEFAULT_TRIGGER_MPS;
	private static double resetMps = 300.0;
	private static final int ARM_HOLD_TICKS = 100;
	private static final int SMOKE_TICKS = 18;
	private static final int GROW_TICKS = 12;
	private static final double SCAN_RANGE = 720.0;
	private static final double SOUND_MPS = 340.0;
	private static final int MAX_LIVE = 8;

	private static final Map<Long, SonicBoomFx> LIVE = new HashMap<>();
	private static final Map<Long, Double> LAST_SPD = new HashMap<>();
	private static final Map<Long, Vec3> LAST_POS = new HashMap<>();
	private static final Map<Long, Boolean> ARMED = new HashMap<>();
	private static final Map<Long, Integer> BELOW = new HashMap<>();
	private static final Map<Long, Integer> HITCH = new HashMap<>();

	private SonicBoomClient() {}

	public static double triggerMps() {
		return triggerMps;
	}

	public static double resetMps() {
		return resetMps;
	}

	public static double setTriggerMps(double mps) {
		triggerMps = Mth.clamp(mps, 1.0, 2000.0);
		resetMps = Math.max(0.5, triggerMps * 0.88);
		if (resetMps >= triggerMps - 0.5) resetMps = triggerMps * 0.7;
		BELOW.clear();
		ARMED.clear();
		LAST_SPD.clear();
		HITCH.clear();
		return triggerMps;
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		LIVE.clear();
		LAST_SPD.clear();
		LAST_POS.clear();
		ARMED.clear();
		BELOW.clear();
		HITCH.clear();
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		if (!VS2ReflectionHelper.isVS2Present()) return;
		try {
			tickShips(mc);
			advanceFx(mc.level);
		} catch (Throwable ignored) {
		}
	}

	private static void tickShips(Minecraft mc) {
		ClientLevel level = mc.level;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		Player player = mc.player;
		Object rideShip = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(player.position()));
		long rideId = rideShip == null ? 0L : VS2ReflectionHelper.getShipId(rideShip);

		int seen = 0;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			if (seen++ > 64) break;
			if (ship == null) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null || !Double.isFinite(pos.x)) continue;
			int cx = Mth.floor(pos.x) >> 4;
			int cz = Mth.floor(pos.z) >> 4;
			if (VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz)) continue;
			if (pos.distanceToSqr(cam) > SCAN_RANGE * SCAN_RANGE) continue;
			AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
			if (worldBox != null) {
				double span = Math.max(worldBox.getXsize(), Math.max(worldBox.getYsize(), worldBox.getZsize()));
				if (span < 2.4) continue;
			}
			long id = VS2ReflectionHelper.getShipId(ship);
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
			double spd = vel == null ? 0.0 : vel.length();
			if (!Double.isFinite(spd)) spd = 0.0;
			Vec3 lastPos = LAST_POS.put(id, pos);
			Vec3 move = vel;
			if (lastPos != null) {
				Vec3 d = pos.subtract(lastPos);
				double delta = d.length() * 20.0;
				if (delta < 800.0 && delta > 0.05) {
					spd = Math.max(spd, delta);
					move = d;
				}
			}
			Double lastSpd = LAST_SPD.get(id);
			double snap = snapMps();
			boolean dropSnap = lastSpd != null && lastSpd >= resetMps && (lastSpd - spd) > snap;
			int hitch = HITCH.getOrDefault(id, 0);
			if (dropSnap && hitch + 1 < ARM_HOLD_TICKS) {
				HITCH.put(id, hitch + 1);
			} else {
				HITCH.put(id, 0);
				if (dropSnap) {
					ARMED.put(id, true);
					BELOW.put(id, ARM_HOLD_TICKS);
				}
				lastSpd = LAST_SPD.put(id, spd);
				if (!dropSnap) updateArm(id, spd, lastSpd);
				boolean armed = Boolean.TRUE.equals(ARMED.get(id));
				boolean crossed = lastSpd != null && spd >= triggerMps && lastSpd < triggerMps;
				boolean hitchRecover = lastSpd != null && lastSpd < triggerMps * 0.45 && (spd - lastSpd) > snap;
				if (hitchRecover) {
					ARMED.put(id, false);
					BELOW.put(id, 0);
				} else if (!dropSnap && LIVE.get(id) == null && armed && crossed) {
					ARMED.put(id, false);
					BELOW.put(id, 0);
					begin(level, id, pos, move, ship, worldBox, cam, rideId == id);
				}
			}

			SonicBoomFx live = LIVE.get(id);
			if (live != null && live.smokeLeft > 0) {
				puffFollow(level, live, pos, move);
			}
		}
		if (LIVE.isEmpty() && LAST_SPD.size() > 180) {
			LAST_SPD.clear();
			LAST_POS.clear();
			ARMED.clear();
			BELOW.clear();
			HITCH.clear();
		}
	}

	private static double snapMps() {
		return Math.max(28.0, triggerMps * 0.30);
	}

	private static void updateArm(long id, double spd, Double lastSpd) {
		if (lastSpd == null) {
			ARMED.put(id, spd < triggerMps);
			BELOW.put(id, spd < resetMps ? 1 : 0);
			return;
		}
		if (spd < resetMps) {
			int n = BELOW.getOrDefault(id, 0) + 1;
			BELOW.put(id, n);
			if (n >= ARM_HOLD_TICKS) ARMED.put(id, true);
		} else {
			BELOW.put(id, 0);
		}
	}

	private static SonicBoomFx begin(ClientLevel level, long id, Vec3 pos, Vec3 vel, Object ship,
									  AABB worldBox, Vec3 cam, boolean riding) {
		Vec3 dir = unit(vel);
		if (dir == null) return null;
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		AABB box = yard != null ? yard : worldBox;
		double sx = 8, sy = 4, sz = 8;
		if (box != null) {
			sx = Math.max(2.0, box.getXsize());
			sy = Math.max(2.0, box.getYsize());
			sz = Math.max(2.0, box.getZsize());
		}
		double longest = Math.max(sx, Math.max(sy, sz));
		double shortest = Math.min(sx, Math.min(sy, sz));
		double mid = sx + sy + sz - longest - shortest;
		double halfLen = Mth.clamp(longest * 0.46, 2.2, 32.0);
		double hullR = Mth.clamp(0.52 * mid, 1.3, 14.0);
		double puffScale = Mth.clamp(hullR * 1.35 + shortest * 0.35, 6.0, 24.0);

		Vec3 shock = pos.add(dir.scale(halfLen * 0.85));
		spawn(level, ModParticles.WARIUM_SHOCK_RING.get(), shock.x, shock.y, shock.z, 0, 0, 0);

		if (LIVE.size() >= MAX_LIVE) {
			Iterator<Map.Entry<Long, SonicBoomFx>> it = LIVE.entrySet().iterator();
			if (it.hasNext()) it.remove();
		}
		SonicBoomFx fx = new SonicBoomFx();
		fx.shipId = id;
		fx.smokeLeft = SMOKE_TICKS;
		fx.puffPhase = 0;
		fx.halfLen = halfLen;
		fx.hullR = hullR;
		fx.puffScale = puffScale;
		fx.riding = riding;
		fx.boomX = shock.x;
		fx.boomY = shock.y;
		fx.boomZ = shock.z;
		fx.soundDelay = riding ? -1 : Mth.clamp((int) Math.round(pos.distanceTo(cam) / SOUND_MPS * 20.0), 0, 80);
		fx.band = pos.distanceTo(cam) < 72.0 ? (byte) 0 : pos.distanceTo(cam) < 210.0 ? (byte) 1 : (byte) 2;
		fx.soundDone = riding;
		LIVE.put(id, fx);
		return fx;
	}

	private static void puffFollow(ClientLevel level, SonicBoomFx fx, Vec3 pos, Vec3 vel) {
		Vec3 dir = unit(vel);
		if (dir == null) return;
		double[] uv = basis(dir.x, dir.y, dir.z);
		ParticleOptions vapor = ModParticles.SONIC_BOOM_VAPOR.get();
		RandomSource rng = level.random;
		int age = SMOKE_TICKS - fx.smokeLeft;
		float grow = Mth.clamp(age / (float) GROW_TICKS, 0.06f, 1.0f);
		int phase = fx.puffPhase++;
		int rings = age < 10 ? 2 : 3;
		for (int i = 0; i < rings; i++) {
			double t;
			if (i == rings - 1) {
				t = grow;
			} else {
				t = rng.nextDouble() * grow;
			}
			double s = Mth.lerp(t, fx.halfLen * 0.18, -fx.halfLen * 1.38);
			double r = Mth.lerp(t, fx.hullR * 0.12, fx.hullR * 2.85);
			int segs = t < 0.18 ? 5 : 10;
			double puff = fx.puffScale * (0.55 + 0.55 * t);
			for (int j = 0; j < segs; j++) {
				double ang = (j / (double) segs) * Math.PI * 2.0 + phase * 0.13 + i * 0.27;
				double ca = Math.cos(ang), sa = Math.sin(ang);
				double jx = (rng.nextDouble() - 0.5) * r * 0.16;
				double jy = (rng.nextDouble() - 0.5) * r * 0.12;
				double jz = (rng.nextDouble() - 0.5) * r * 0.16;
				double px = pos.x + dir.x * s + uv[0] * r * ca + uv[3] * r * sa + jx;
				double py = pos.y + dir.y * s + uv[1] * r * ca + uv[4] * r * sa + jy;
				double pz = pos.z + dir.z * s + uv[2] * r * ca + uv[5] * r * sa + jz;
				spawn(level, vapor, px, py, pz, puff, 0, 0);
			}
		}
	}

	private static void advanceFx(ClientLevel level) {
		Iterator<Map.Entry<Long, SonicBoomFx>> it = LIVE.entrySet().iterator();
		while (it.hasNext()) {
			SonicBoomFx fx = it.next().getValue();
			if (fx.smokeLeft > 0) fx.smokeLeft--;
			if (!fx.soundDone) {
				if (fx.soundDelay > 0) {
					fx.soundDelay--;
				} else {
					playBoom(level, fx);
					fx.soundDone = true;
				}
			}
			if (fx.smokeLeft <= 0 && fx.soundDone) it.remove();
		}
	}

	private static void playBoom(ClientLevel level, SonicBoomFx fx) {
		SoundEvent snd = fx.band == 0
				? ModSounds.SONIC_BOOM_NEAR.get()
				: fx.band == 1 ? ModSounds.SONIC_BOOM_MID.get() : ModSounds.SONIC_BOOM_FAR.get();
		if (snd == null) return;
		float vol = fx.band == 0 ? 1.15f : fx.band == 1 ? 0.95f : 0.88f;
		float pitch = 0.96f + level.random.nextFloat() * 0.08f;
		level.playLocalSound(fx.boomX, fx.boomY, fx.boomZ, snd, SoundSource.WEATHER, vol, pitch, false);
		if (fx.band == 0) {
			ClientRecoilHandler.triggerScreenShake(1.55f, 12);
		} else if (fx.band == 1) {
			ClientRecoilHandler.triggerScreenShake(0.45f, 6);
		}
	}

	private static void spawn(ClientLevel level, ParticleOptions type,
							   double x, double y, double z, double vx, double vy, double vz) {
		if (type == null) return;
		level.addAlwaysVisibleParticle(type, true, x, y, z, vx, vy, vz);
	}

	private static Vec3 unit(Vec3 v) {
		if (v == null) return null;
		double l = v.length();
		if (l < 1.0e-4) return null;
		return v.scale(1.0 / l);
	}

	private static double[] basis(double fx, double fy, double fz) {
		double ax = Math.abs(fy) > 0.94 ? 1.0 : 0.0;
		double ay = Math.abs(fy) > 0.94 ? 0.0 : 1.0;
		double ux = fy * 0.0 - fz * ay;
		double uy = fz * ax - fx * 0.0;
		double uz = fx * ay - fy * ax;
		double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (ul < 1.0e-6) {
			ux = 0;
			uy = 0;
			uz = 1;
			ul = 1;
		}
		ux /= ul;
		uy /= ul;
		uz /= ul;
		double vx = fy * uz - fz * uy;
		double vy = fz * ux - fx * uz;
		double vz = fx * uy - fy * ux;
		return new double[]{ux, uy, uz, vx, vy, vz};
	}
}
