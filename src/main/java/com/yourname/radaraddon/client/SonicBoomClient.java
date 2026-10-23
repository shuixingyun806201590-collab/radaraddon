package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.particle.SonicBoomVaporParticle;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Sonic booms and vapour cones, all client-side (user 10-23 redo; the old version played once when a hull crossed
 * 340 m/s, and AI fighters also boomed from the server whenever they lit the afterburner).
 * - Boom: every VS craft and this mod's rounds keep a 20 s flight path (SonicBoomTrack); the listener hears the shock
 *   when the Mach cone of a supersonic stretch sweeps the camera, once per pass, as a double crack (N-wave head and tail),
 *   loudness by Mach, body length and distance. The pilot of that craft hears nothing; subsonic bodies never boom.
 * - Vapour: a transonic condensation cone rides the hull while it flies at about Mach 0.93-1.05, thicker in rain or
 *   over water and thinner high up.
 * Top-level class, no inner types.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicBoomClient {

	/** Speed of sound, m/s (blocks/s). /sonicboom changes it (lower it to test with slow craft). */
	public static final double DEFAULT_SOUND_MPS = 340.0;
	private static double soundMps = DEFAULT_SOUND_MPS;
	static boolean debug;
	static final double SCAN = 4000.0, MIN_SPAN = 2.4, ROUND_LENGTH = 5.0, NEAR = 150.0, MID = 700.0;
	static final int MAX_SHIPS = 64, FORGET_TICKS = 60;
	/** "volume" of sonic_boom_near / mid / far in sounds.json. */
	static final float[] BAND_JSON_VOLUME = {3.4f, 2.6f, 2.2f};

	private static final Map<Long, SonicBoomTrack> SHIPS = new HashMap<>();
	private static final Map<Integer, SonicBoomTrack> ROUNDS = new HashMap<>();
	private static final List<SonicBoomFx> CRACKS = new ArrayList<>();
	private static double lastNow = Double.NaN;
	private static long tick;

	private SonicBoomClient() {}

	public static double soundMps() { return soundMps; }

	public static double setSoundMps(double mps) {
		soundMps = Mth.clamp(mps, 1.0, 2000.0);
		return soundMps;
	}

	public static boolean toggleDebug() { return debug = !debug; }

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		SHIPS.clear();
		ROUNDS.clear();
		CRACKS.clear();
		lastNow = Double.NaN;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		try {
			double now = System.nanoTime() / 1.0e9, from = Double.isNaN(lastNow) ? now : lastNow;
			lastNow = now;
			tick++;
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			if (VS2ReflectionHelper.isVS2Present()) ships(mc.level, mc, cam, now, from);
			rounds(mc.level, cam, now, from);
			cracks(mc.level);
			if (tick % 40 == 0) {
				SHIPS.values().removeIf(t -> tick - t.seen > FORGET_TICKS);
				ROUNDS.values().removeIf(t -> tick - t.seen > FORGET_TICKS);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void ships(ClientLevel level, Minecraft mc, Vec3 cam, double now, double from) {
		Object rideShip = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(mc.player.position()));
		long rideId = rideShip == null ? 0L : VS2ReflectionHelper.getShipId(rideShip);
		int seen = 0;
		for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
			if (ship == null || seen >= MAX_SHIPS) continue;
			Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
			if (pos == null || !Double.isFinite(pos.x) || pos.distanceToSqr(cam) > SCAN * SCAN) continue;
			if (VS2ReflectionHelper.isOfficialShipyardChunk(level, Mth.floor(pos.x) >> 4, Mth.floor(pos.z) >> 4)) continue;
			AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
			if (box == null) box = VS2ReflectionHelper.getShipAABB(ship);
			double sx = box == null ? 8 : box.getXsize(), sy = box == null ? 4 : box.getYsize(), sz = box == null ? 8 : box.getZsize();
			double longest = Math.max(sx, Math.max(sy, sz));
			if (longest < MIN_SPAN) continue;
			seen++;
			long id = VS2ReflectionHelper.getShipId(ship);
			SonicBoomTrack t = SHIPS.computeIfAbsent(id, k -> new SonicBoomTrack());
			t.length = longest;
			t.seen = tick;
			t.add(now, pos.x, pos.y, pos.z);
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
			vapour(level, t, pos, vel, sx, sy, sz);
			if (id != rideId) listen(level, t, cam, now, from, "#" + id);
		}
	}

	/** This mod's rounds (missiles, shells): a supersonic missile cracks as it passes. */
	private static void rounds(ClientLevel level, Vec3 cam, double now, double from) {
		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof Projectile) || e.isRemoved() || e.distanceToSqr(cam) > SCAN * SCAN) continue;
			ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
			if (key == null || !RadarAddonMod.MOD_ID.equals(key.getNamespace())) continue;
			SonicBoomTrack t = ROUNDS.get(e.getId());
			if (t == null) {
				// Speed comes from the path, not getDeltaMovement(): the velocity packet is clamped to 3.9 blocks/tick (78 m/s).
				ROUNDS.put(e.getId(), t = new SonicBoomTrack());
				t.length = ROUND_LENGTH;
			}
			t.seen = tick;
			t.add(now, e.getX(), e.getY(), e.getZ());
			listen(level, t, cam, now, from, e.getType().toShortString());
		}
	}

	private static void listen(ClientLevel level, SonicBoomTrack t, Vec3 cam, double now, double from, String who) {
		if (!t.supersonicWithin(soundMps)) return;
		double[] hit = t.boom(cam.x, cam.y, cam.z, from, now, soundMps);
		if (hit == null) return;
		double mach = hit[2], dist = hit[3], loud = SonicBoomTrack.loudness(mach, t.length, dist);
		if (loud < 0.03) return;
		byte band = dist < NEAR ? (byte) 0 : dist < MID ? (byte) 1 : (byte) 2;
		// The sound engine multiplies by the sounds.json volume (3.4 / 2.6 / 2.2) and clamps at 1: divide it out, or
		// nearly every boom plays at full volume and loudness by distance is lost.
		float vol = (float) (Mth.clamp(loud, 0.08, 1.0) / BAND_JSON_VOLUME[band]);
		float pitch = (float) (0.94 + level.random.nextFloat() * 0.1);
		// Placed a few blocks from the camera toward the emission point: loudness is ours, not vanilla's distance falloff.
		Vec3 dir = new Vec3(hit[4] - cam.x, hit[5] - cam.y, hit[6] - cam.z);
		Vec3 at = dir.lengthSqr() < 1e-6 ? cam : cam.add(dir.normalize().scale(Math.min(8, dist)));
		play(level, band, at.x, at.y, at.z, vol, pitch);
		SonicBoomFx tail = new SonicBoomFx();
		tail.dueTick = tick + SonicBoomTrack.crackGapTicks(t.length);
		tail.x = at.x; tail.y = at.y; tail.z = at.z; tail.band = band; tail.volume = vol * 0.85f; tail.pitch = pitch * 0.97f;
		CRACKS.add(tail);
		if (loud > 0.6) ClientRecoilHandler.triggerScreenShake((float) Math.min(1.6, 0.9 * loud), band == 0 ? 12 : 6);
		if (debug) {
			String line = String.format(java.util.Locale.ROOT, "[SonicBoom] %s M%.2f 距航迹 %.0f 格 延迟 %.1f s 响度 %.2f", who, mach,
					dist, hit[1] - hit[0], loud);
			RadarAddonMod.LOGGER.info(line);
			Minecraft.getInstance().gui.getChat().addMessage(Component.literal(line));
		}
	}

	private static void cracks(ClientLevel level) {
		for (Iterator<SonicBoomFx> it = CRACKS.iterator(); it.hasNext(); ) {
			SonicBoomFx c = it.next();
			if (tick < c.dueTick) continue;
			play(level, c.band, c.x, c.y, c.z, c.volume, c.pitch);
			it.remove();
		}
	}

	private static void play(ClientLevel level, byte band, double x, double y, double z, float vol, float pitch) {
		SoundEvent snd = band == 0 ? ModSounds.SONIC_BOOM_NEAR.get() : band == 1 ? ModSounds.SONIC_BOOM_MID.get() : ModSounds.SONIC_BOOM_FAR.get();
		if (snd != null) level.playLocalSound(x, y, z, snd, SoundSource.WEATHER, vol, pitch, false);
	}

	/** Transonic condensation ring around the hull, behind the nose, while near Mach 1. */
	private static void vapour(ClientLevel level, SonicBoomTrack t, Vec3 pos, Vec3 vel, double sx, double sy, double sz) {
		double mach = t.speed() / soundMps;
		if (mach < 0.9 || mach > 1.08) return;
		double strength = SonicBoomTrack.vapour(mach, humidity(level, pos), pos.y - level.getSeaLevel());
		if (strength < 0.05 || vel == null || vel.lengthSqr() < 1e-4) return;
		ParticleOptions vapor = ModParticles.SONIC_BOOM_VAPOR.get();
		if (vapor == null) return;
		Vec3 dir = vel.normalize();
		double longest = Math.max(sx, Math.max(sy, sz)), shortest = Math.min(sx, Math.min(sy, sz)), mid = sx + sy + sz - longest - shortest;
		// A real cone is about wingspan wide (mid extent) and hugs the airframe from mid-body back.
		double halfLen = Mth.clamp(longest * 0.46, 2.2, 32.0), hullR = Mth.clamp(0.42 * mid, 1.2, 12.0);
		double puff = Mth.clamp(0.28 * mid, 1.5, 8.0) * (0.7 + 0.3 * strength);
		double[] uv = basis(dir.x, dir.y, dir.z);
		RandomSource rng = level.random;
		int segs = (int) Math.round(6 + 12 * strength);
		// Puffs fly with the hull (VS velocity is per second, particles move per tick), so the cone rides the airframe.
		// A new particle is queued and only starts moving a tick later: spawn it one tick ahead or it trails the hull.
		SonicBoomVaporParticle.ride(vel.x / 20.0, vel.y / 20.0, vel.z / 20.0);
		Vec3 at = pos.add(vel.scale(1.0 / 20.0));
		try {
			// The cone's lip sits a little behind the widest part of the airframe and flares out downstream.
			for (int ring = 0; ring < 2; ring++) {
				double s = -halfLen * (0.05 + 0.3 * ring + 0.15 * rng.nextDouble());
				double r = hullR * (1.0 + 0.25 * ring);
				for (int j = 0; j < segs; j++) {
					// Riding puffs pile up over their ~12-tick life; spawn sparsely so the collar stays see-through.
					if (rng.nextDouble() > strength * 0.6) continue;
					double ang = (j + rng.nextDouble() * 0.5) / segs * Math.PI * 2.0;
					double ca = Math.cos(ang), sa = Math.sin(ang);
					double px = at.x + dir.x * s + uv[0] * r * ca + uv[3] * r * sa;
					double py = at.y + dir.y * s + uv[1] * r * ca + uv[4] * r * sa;
					double pz = at.z + dir.z * s + uv[2] * r * ca + uv[5] * r * sa;
					level.addAlwaysVisibleParticle(vapor, true, px, py, pz, puff, 0, 0);
				}
			}
		} finally {
			SonicBoomVaporParticle.ride(0, 0, 0);
		}
	}

	/** 0..1: rain on the spot is saturated air, open water is moist, otherwise middling. */
	private static double humidity(ClientLevel level, Vec3 pos) {
		BlockPos at = BlockPos.containing(pos);
		int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
		if (level.isRainingAt(at.atY(Math.max(at.getY(), top)))) return 1.0;
		BlockPos sea = new BlockPos(at.getX(), level.getSeaLevel() - 1, at.getZ());
		if (level.hasChunkAt(sea) && level.getFluidState(sea).is(FluidTags.WATER)) return 0.8;
		return 0.55;
	}

	private static double[] basis(double fx, double fy, double fz) {
		double ax = Math.abs(fy) > 0.94 ? 1.0 : 0.0, ay = Math.abs(fy) > 0.94 ? 0.0 : 1.0;
		double ux = -fz * ay, uy = fz * ax, uz = fx * ay - fy * ax;
		double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (ul < 1.0e-6) { ux = 0; uy = 0; uz = 1; ul = 1; }
		ux /= ul; uy /= ul; uz /= ul;
		return new double[]{ux, uy, uz, fy * uz - fz * uy, fz * ux - fx * uz, fx * uy - fy * ux};
	}
}
