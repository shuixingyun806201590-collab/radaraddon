package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.ChaseableMunitions;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.levelgen.Heightmap;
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
 *   over water and thinner high up: a milky cone drawn by SonicVapourRenderer.
 * - Dust: a low, fast pass throws up dust (spray over water) along its ground track (SonicDustParticle).
 * SB-02 (user 10-27: no boom was ever heard): Mach 1 is a game-scale 100 m/s ("MC和现实本来就要缩比例 大概是100m/s"; AI jets
 * cruise at 48-55 m/s and no craft here reached the real 340), and a craft whose vapour cloud shows booms ("只要有那个音爆云效果你
 * 就响"): heard after distance / c (at most 3 s), the pilot's own muffled. Speed is sampled on the tick clock from the ship's tick
 * transform (render transforms move per frame and read frame jitter as speed); rounds are the chaseable munitions only (no
 * bullets), at most MAX_BOOMS_PER_S new booms a second.
 * Top-level class, no inner types.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SonicBoomClient {

	/** Game-scale speed of sound, m/s (blocks/s): Mach for the boom, the vapour cloud and the dust (SB-02). */
	public static final double DEFAULT_SOUND_MPS = 100.0;
	private static double soundMps = DEFAULT_SOUND_MPS;
	static boolean debug;
	static final double SCAN = 4000.0, MIN_SPAN = 2.4, ROUND_LENGTH = 5.0, NEAR = 150.0, MID = 700.0;
	static final int MAX_SHIPS = 64, FORGET_TICKS = 60, MAX_BOOMS_PER_S = 6;
	/** Loudness of the pilot's own vapour-onset boom (muffled in the cockpit). */
	static final double PILOT_LOUDNESS = 0.35;
	/** "volume" of sonic_boom_near / mid / far in sounds.json. */
	static final float[] BAND_JSON_VOLUME = {3.4f, 2.6f, 2.2f};

	private static final Map<Long, SonicBoomTrack> SHIPS = new HashMap<>();
	private static final Map<Integer, SonicBoomTrack> ROUNDS = new HashMap<>();
	private static final List<SonicBoomFx> CRACKS = new ArrayList<>();
	private static final double[] PREV = new double[3];
	private static double lastNow = Double.NaN;
	private static long tick;
	private static final long[] RECENT = new long[MAX_BOOMS_PER_S];
	private static int recentAt;
	private static boolean warned;

	private SonicBoomClient() {}

	public static double soundMps() { return soundMps; }

	public static double setSoundMps(double mps) {
		soundMps = Mth.clamp(mps, 1.0, 2000.0);
		return soundMps;
	}

	public static boolean toggleDebug() { return debug = !debug; }

	/** Client tick counter (vapour state freshness). */
	static long tick() { return tick; }

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		SHIPS.clear();
		ROUNDS.clear();
		CRACKS.clear();
		lastNow = Double.NaN;
		warned = false;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
		try {
			tick++;
			// Tick clock: the samples are tick positions; wall time between ticks varies (several ticks can run in one frame).
			double now = tick / 20.0, from = Double.isNaN(lastNow) ? now : lastNow;
			lastNow = now;
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			if (VS2ReflectionHelper.isVS2Present()) ships(mc.level, mc, cam, now, from);
			rounds(mc.level, cam, now, from);
			cracks(mc.level, cam);
			if (tick % 40 == 0) {
				SHIPS.values().removeIf(t -> tick - t.seen > FORGET_TICKS);
				ROUNDS.values().removeIf(t -> tick - t.seen > FORGET_TICKS);
			}
		} catch (Throwable e) {
			// Booms, cloud and dust are cosmetic: never crash the client tick, but say why they stopped (once a session).
			if (!warned) {
				warned = true;
				RadarAddonMod.LOGGER.warn("[SonicBoom] client tick failed; logged once per session", e);
			}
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
			AABB yard = VS2ReflectionHelper.getShipyardAABB(ship), box = yard != null ? yard : VS2ReflectionHelper.getShipAABB(ship);
			double sx = box == null ? 8 : box.getXsize(), sy = box == null ? 4 : box.getYsize(), sz = box == null ? 8 : box.getZsize();
			double longest = Math.max(sx, Math.max(sy, sz));
			if (longest < MIN_SPAN) continue;
			seen++;
			long id = VS2ReflectionHelper.getShipId(ship);
			SonicBoomTrack t = SHIPS.computeIfAbsent(id, k -> new SonicBoomTrack());
			t.length = longest;
			t.seen = tick;
			Vec3 at = VS2ReflectionHelper.getTickPositionInWorld(ship);
			if (at != null) t.add(now, at.x, at.y, at.z);
			Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
			double cloud = vapour(level, id, id == rideId, t, pos, vel, yard, sx, sy, sz);
			dust(level, t, pos, sx, sy, sz);
			if (t.barrier(now, cloud > 0)) barrier(level, t, id == rideId, cam, pos, now);
			if (id != rideId) listen(level, t, cam, now, from, "#" + id);
		}
	}

	/** This mod's missiles, rockets, guided shells and bombs (ChaseableMunitions; not bullets): a supersonic one cracks as it passes. */
	private static void rounds(ClientLevel level, Vec3 cam, double now, double from) {
		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof Projectile) || e.isRemoved() || e.distanceToSqr(cam) > SCAN * SCAN) continue;
			ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
			if (key == null || !RadarAddonMod.MOD_ID.equals(key.getNamespace()) || !ChaseableMunitions.isChaseable(e)) continue;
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
		if (loud < 0.03 || !rateOk()) return;
		byte band = band(dist);
		float vol = volume(loud, band), pitch = (float) (0.94 + level.random.nextFloat() * 0.1);
		float shake = loud > 0.6 ? (float) Math.min(1.6, 0.9 * loud) : 0;
		queue(tick, hit[4], hit[5], hit[6], band, vol, pitch, shake);
		queue(tick + SonicBoomTrack.crackGapTicks(t.length), hit[4], hit[5], hit[6], band, vol * 0.85f, pitch * 0.97f, 0);
		if (debug) {
			String line = String.format(java.util.Locale.ROOT, "[SonicBoom] %s M%.2f 距航迹 %.0f 格 延迟 %.1f s 响度 %.2f", who, mach,
					dist, hit[1] - hit[0], loud);
			RadarAddonMod.LOGGER.info(line);
			Minecraft.getInstance().gui.getChat().addMessage(Component.literal(line));
		}
	}

	/**
	 * SB-02: the vapour cloud just showed on this body. Its boom is heard after distance / c (at most 3 s); the pilot hears a
	 * muffled one at once. A cone boom of the same pass is then quiet for QUIET_S.
	 */
	private static void barrier(ClientLevel level, SonicBoomTrack t, boolean ridden, Vec3 cam, Vec3 pos, double now) {
		double dist = ridden ? 0 : cam.distanceTo(pos);
		double loud = ridden ? PILOT_LOUDNESS : SonicBoomTrack.loudness(SonicBoomTrack.BARRIER_MACH, t.length, dist);
		if (loud < 0.03 || !rateOk()) return;
		double delay = ridden ? 0 : SonicBoomTrack.barrierDelay(dist, soundMps);
		t.quietUntil = now + delay + SonicBoomTrack.QUIET_S;
		byte band = band(dist);
		float vol = volume(loud, band), pitch = (float) (0.94 + level.random.nextFloat() * 0.1);
		float shake = ridden ? 0.3f : loud > 0.6 ? (float) Math.min(1.6, 0.9 * loud) : 0;
		Vec3 src = ridden ? cam : pos;
		long due = tick + Math.round(delay * 20);
		queue(due, src.x, src.y, src.z, band, vol, pitch, shake);
		queue(due + SonicBoomTrack.crackGapTicks(t.length), src.x, src.y, src.z, band, vol * 0.85f, pitch * 0.97f, 0);
		if (debug) {
			String line = String.format(java.util.Locale.ROOT, "[SonicBoom] 凝结云出现 %s 距 %.0f 格 延迟 %.1f s 响度 %.2f",
					ridden ? "本机" : "", dist, delay, loud);
			RadarAddonMod.LOGGER.info(line);
			Minecraft.getInstance().gui.getChat().addMessage(Component.literal(line));
		}
	}

	/** At most MAX_BOOMS_PER_S new booms a second (a rocket salvo must not machine-gun cracks). */
	private static boolean rateOk() {
		long oldest = RECENT[recentAt];
		if (oldest != 0 && tick - oldest < 20) return false;
		RECENT[recentAt] = tick;
		recentAt = (recentAt + 1) % RECENT.length;
		return true;
	}

	private static byte band(double dist) {
		return dist < NEAR ? (byte) 0 : dist < MID ? (byte) 1 : (byte) 2;
	}

	/**
	 * The sound engine multiplies by the sounds.json volume (3.4 / 2.6 / 2.2) and clamps at 1: divide it out, or nearly every boom
	 * plays at full volume and loudness by distance is lost.
	 */
	private static float volume(double loud, byte band) {
		return (float) (Mth.clamp(loud, 0.08, 1.0) / BAND_JSON_VOLUME[band]);
	}

	private static void queue(long due, double x, double y, double z, byte band, float vol, float pitch, float shake) {
		SonicBoomFx c = new SonicBoomFx();
		c.dueTick = due;
		c.x = x; c.y = y; c.z = z; c.band = band; c.volume = vol; c.pitch = pitch; c.shake = shake;
		CRACKS.add(c);
	}

	/** Due cracks play a few blocks from the camera toward their source: loudness is ours, not vanilla's distance falloff. */
	private static void cracks(ClientLevel level, Vec3 cam) {
		for (Iterator<SonicBoomFx> it = CRACKS.iterator(); it.hasNext(); ) {
			SonicBoomFx c = it.next();
			if (tick < c.dueTick) continue;
			it.remove();
			double dx = c.x - cam.x, dy = c.y - cam.y, dz = c.z - cam.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double k = d < 1e-3 ? 0 : Math.min(8, d) / d;
			play(level, c.band, cam.x + dx * k, cam.y + dy * k, cam.z + dz * k, c.volume, c.pitch);
			if (c.shake > 0) ClientRecoilHandler.triggerScreenShake(c.shake, c.band == 0 ? 12 : 6);
		}
	}

	private static void play(ClientLevel level, byte band, double x, double y, double z, float vol, float pitch) {
		SoundEvent snd = band == 0 ? ModSounds.SONIC_BOOM_NEAR.get() : band == 1 ? ModSounds.SONIC_BOOM_MID.get() : ModSounds.SONIC_BOOM_FAR.get();
		// BLOCKS, the explosions' slider (SB-02): players turn WEATHER down to mute rain, which also muted every boom.
		if (snd != null) level.playLocalSound(x, y, z, snd, SoundSource.BLOCKS, vol, pitch, false);
	}

	/**
	 * Transonic vapour cone near Mach 1: feeds {@link SonicVapourRenderer}, which draws it as one smooth milky bowl on the
	 * hull (no particles: puffs read as lumps, user 10-23). Returns the cloud's strength (0: not showing).
	 */
	private static double vapour(ClientLevel level, long id, boolean ridden, SonicBoomTrack t, Vec3 pos, Vec3 vel, AABB yard,
							   double sx, double sy, double sz) {
		double mach = t.speed() / soundMps;
		boolean moving = vel != null && vel.lengthSqr() > 1e-4;
		double strength = !moving || mach < 0.9 || mach > 1.08 ? 0
				: SonicBoomTrack.vapour(mach, humidity(level, pos), pos.y - level.getSeaLevel());
		if (strength < 0.05) strength = 0;
		SonicVapourState s = strength > 0 ? SonicVapourRenderer.state(id) : SonicVapourRenderer.peek(id);
		if (s == null) return strength;
		double longest = Math.max(sx, Math.max(sy, sz));
		s.target = strength;
		s.tick = tick;
		s.ridden = ridden;
		s.length = longest;
		s.span = sx + sy + sz - longest - Math.min(sx, Math.min(sy, sz));
		s.wx = pos.x; s.wy = pos.y; s.wz = pos.z;
		if (yard != null) {
			Vec3 c = yard.getCenter();
			s.yx = c.x; s.yy = c.y; s.yz = c.z;
		} else {
			s.yx = Double.NaN;
		}
		if (moving) {
			Vec3 dir = vel.normalize();
			s.dx = dir.x; s.dy = dir.y; s.dz = dir.z;
		}
		return strength;
	}

	/**
	 * Ground dust under a low, fast pass: from Mach 0.75 (full at 1.1) below max(30, 2.5 span) blocks of clearance,
	 * stronger the lower. Puffs along this tick's ground track, thrown sideways fast enough that the band fans into a cone;
	 * light tan tinted 20 % toward the ground block's map colour. Over water it is sea spray instead (user 10-23): white
	 * puffs thrown higher that fall back, plus vanilla splash droplets.
	 */
	private static void dust(ClientLevel level, SonicBoomTrack t, Vec3 pos, double sx, double sy, double sz) {
		double mach = t.speed() / soundMps, fast = Mth.clamp((mach - 0.75) / 0.35, 0, 1);
		if (fast <= 0 || !t.previous(PREV)) return;
		int gx = Mth.floor(pos.x), gz = Mth.floor(pos.z);
		if (!level.hasChunk(gx >> 4, gz >> 4)) return;
		double longest = Math.max(sx, Math.max(sy, sz)), span = sx + sy + sz - longest - Math.min(sx, Math.min(sy, sz));
		double h = pos.y - level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz), hMax = Math.max(30, 2.5 * span);
		if (h < -2 || h >= hMax) return;
		double mx = pos.x - PREV[0], mz = pos.z - PREV[2], step = Math.sqrt(mx * mx + mz * mz);
		if (step < 1e-3 || step > 200) return;
		double strength = fast * (1 - Math.max(0, h) / hMax);
		double ax = mx / step, az = mz / step, wide = 0.2 * span + 0.2 * Math.max(0, h);
		RandomSource rng = level.random;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = (int) Math.round((8 + 30 * strength) * particleShare()); i > 0; i--) {
			double u = rng.nextDouble(), side = rng.nextDouble() * 2 - 1, back = rng.nextDouble() * 0.5 * longest;
			double x = PREV[0] + mx * u - ax * back - az * side * wide, z = PREV[2] + mz * u - az * back + ax * side * wide;
			int bx = Mth.floor(x), bz = Mth.floor(z);
			if (!level.hasChunk(bx >> 4, bz >> 4)) continue;
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
			at.set(bx, top - 1, bz);
			// Sideways at up to 45 % of the jet's speed: older puffs lie further back and further out (and have grown), so the
			// band fans into a cone behind the jet (user 10-23).
			double out = (0.15 + 0.85 * rng.nextDouble()) * 0.45 * step * Math.sqrt(strength) * Math.signum(side);
			double along = 0.12 * step * rng.nextDouble(), vx = -az * out + ax * along, vz = ax * out + az * along;
			if (level.getFluidState(at).is(FluidTags.WATER)) {
				SonicDustParticle.spray(level, x, top + 0.2 + rng.nextDouble(), z, vx, (0.35 + 0.55 * rng.nextDouble()) * Math.sqrt(strength), vz,
						(float) ((3 + 3 * rng.nextDouble()) * (0.7 + 0.6 * strength)));
				// SplashParticle takes the horizontal speed and pops up on its own when vy is 0.
				if (rng.nextDouble() < 0.6) level.addAlwaysVisibleParticle(ParticleTypes.SPLASH, true, x, top + 0.1, z, vx * 0.6, 0, vz * 0.6);
				continue;
			}
			int c = level.getBlockState(at).getMapColor(level, at).col;
			SonicDustParticle.spawn(level, x, top + 0.3 + 1.5 * rng.nextDouble(), z, vx, 0.15 + 0.35 * rng.nextDouble() * strength, vz,
					(float) ((5 + 5 * rng.nextDouble()) * (0.7 + 0.6 * strength)),
					0.656f + 0.2f * ((c >> 16 & 255) / 255f), 0.608f + 0.2f * ((c >> 8 & 255) / 255f), 0.512f + 0.2f * ((c & 255) / 255f));
		}
	}

	private static double particleShare() {
		ParticleStatus p = Minecraft.getInstance().options.particles().get();
		return p == ParticleStatus.ALL ? 1.0 : p == ParticleStatus.DECREASED ? 0.5 : 0.2;
	}

	/** 0..1: rain on the spot is saturated air, open water is moist, otherwise middling. */
	private static double humidity(ClientLevel level, Vec3 pos) {
		BlockPos at = BlockPos.containing(pos);
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
		if (level.isRainingAt(at.atY(Math.max(at.getY(), top)))) return 1.0;
		BlockPos sea = new BlockPos(at.getX(), level.getSeaLevel() - 1, at.getZ());
		if (level.hasChunkAt(sea) && level.getFluidState(sea).is(FluidTags.WATER)) return 0.8;
		return 0.55;
	}
}
