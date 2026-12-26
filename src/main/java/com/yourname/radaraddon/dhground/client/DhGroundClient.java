package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundAskPacket;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundGroupRule;
import com.yourname.radaraddon.dhground.DhGroundLane;
import com.yourname.radaraddon.dhground.DhGroundMotion;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundQuiet;
import com.yourname.radaraddon.dhground.DhGroundRate;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTilesPacket;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-024 B, the client's part: rough ground far ahead of a fast aircraft, drawn by Distant Horizons.
 * <p>
 * Why: Distant Horizons draws only the far terrain it has, and what it has not it makes outwards from where the player
 * is, at tens of chunks a second. At 200 m/s nothing of that is ever ahead, and over land nobody has been to there is
 * no ground at all. So, flying faster than `minSpeed`, the tiles of a lane ahead ({@link DhGroundLane}) for which
 * neither chunks nor Distant Horizons' own terrain are there are asked of the server, which answers heights and biomes
 * straight from the world generator; each is handed to Distant Horizons as one group of plain coloured boxes
 * ({@link DhGroundDraw}). It is a stand-in: taken away again where chunks or Distant Horizons' own terrain have come,
 * and once it lies far behind. Nothing is stored.
 * <p>
 * Where one is and how fast is the camera's place by the clock: that is the place in the world also for one who sits
 * in a seat of a ship. Everything asked of Distant Horizons is asked on two threads of this class's own, one that has
 * it draw and one that asks whether it has terrain; the client's tick only decides.
 * <p>
 * Asking Distant Horizons whether it has terrain reads its database, behind whatever Distant Horizons itself is doing
 * with it: seconds at times, and just then when it is busy making terrain, which is over land it has nothing of
 * (container, 11-18: with every tile waiting for that answer first, nothing new was drawn for five seconds at a time at
 * 250 m/s). So a tile is asked of the server at once and Distant Horizons at the same time, and taken away again
 * should it turn out to have terrain there.
 * <p>
 * DH-B2-P0 (PL-025 H2a): there was a second way, over land Distant Horizons had lately been answering "yes" for (a
 * dedicated server's pregenerated land) a tile waited for its answer first. That is where the database is busiest, and
 * on a dedicated server nothing new was drawn: gone. Its answers only ever take tiles away; what the server works out
 * for nothing is held by its cache and the allowance. When to stop asking: {@link DhGroundQuiet}. Every ten seconds of
 * flight one line `[DhGround]` goes into the log (client.logSummary), so that a log is all one has to send.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundClient {
	/** ns: an answer the server owes is asked for again after this; a tile with real ground is looked at again after that; a drawn one is asked about every so often. */
	private static final long ASK_AGAIN = 4_000_000_000L, REAL_AGAIN = 60_000_000_000L, LOOK_AGAIN = 5_000_000_000L;
	/** REAL_AGAIN went from 30 to 60 s (DH-B2-P1): a tile where chunks came is not drawn again for a minute (it went back and forth at the edge of what is loaded). */
	/** Tiles' boxes made on the drawing thread: {key (Long), boxes (List, null: failed), generation (Integer)}. */
	private static final ConcurrentLinkedQueue<Object[]> BUILT = new ConcurrentLinkedQueue<>();
	private static final Map<Long, DhGroundCell> CELLS = new HashMap<>();
	private static final long UNWANTED = 3_000_000_000L;
	private static long leftBehind;
	private static long rebuilt, groupsAdded, groupsRemoved, loadedAway;
	/** Tiles asked of the server and not yet answered, at the most; tiles Distant Horizons is being asked about at one time; drawn tiles it is asked about again in one sweep. */
	private static final int OWED = 144, LOOKING = 48, LOOK_A_SWEEP = 4;
	/** ns: an answer Distant Horizons owes for longer than this is not waited for any more. */
	private static final long LOOK_TOO_LONG = 8_000_000_000L;
	private static final Map<Long, DhGroundShown> TILES = new HashMap<>();
	/** From the thread that talks to Distant Horizons: {key, what (0: has it terrain there, 1: drawn), answer, generation}. */
	private static final ConcurrentLinkedQueue<long[]> DONE = new ConcurrentLinkedQueue<>();
	private static ConcurrentHashMap<Integer, DhGroundLook> LOOKS = new ConcurrentHashMap<>();
	private static final DhGroundMotion MOTION = new DhGroundMotion();
	private static ExecutorService drawer, looker;
	private static ClientLevel level;
	private static volatile Object dhLevel;
	/** Goes up whenever everything is dropped: what was under way before that is not for this world any more. */
	private static volatile int generation;
	private static int tick, world;
	private static long drawn, takenAway, asked, answered, dhHas, dhHasNot, dhUnknown, chunksThere, failed, nothing, replaced;
	/** Groups Distant Horizons would not take away again; and those that were not there to be taken away because their world had gone with them (counted on the thread that asks it). */
	private static final java.util.concurrent.atomic.AtomicLong notTakenAway = new java.util.concurrent.atomic.AtomicLong(), goneWithWorld = new java.util.concurrent.atomic.AtomicLong();
	/** Distant Horizons' handle of the world that was dropped last: for boxes that were being made at that moment. */
	private static volatile Object droppedLevel;
	private static boolean saidOn, planetRadiusChecked, legacyActive;
	/** How much of what Distant Horizons was lately asked about it had terrain for (0 to 1, the last twenty or so answers; status and log only since DH-B2-P0). */
	private static double known;
	/** When nothing is asked (no answers for ten seconds, or answers without ground). */
	private static final DhGroundQuiet QUIET = new DhGroundQuiet();
	/** For the line in the log: asked, answered, drawn, taken away, Distant Horizons had terrain; and when it was last written (ns). */
	private static final DhGroundRate RATE = new DhGroundRate(7);
	private static long loggedAsked, loggedDrawn;
	/** The thread that is asking Distant Horizons whether it has terrain, and since when (ns; 0: it is not). */
	private static volatile Thread lookThread;
	private static volatile long lookStarted;
	/** Answers given up waiting for: in all, and running (none came in between). */
	private static long lookGivenUp;
	private static int lookGivenUpRunning;

	private DhGroundClient() {
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		long start = CombatPerfProbe.start();
		tickClientTerrain(Minecraft.getInstance());
		CombatPerfProbe.end(CombatPerfProbe.DH_TICK_NS, start);
	}

	private static void tickClientTerrain(Minecraft mc) {
		// The atlas and integrated server share this signal even in native terrain mode.
		// Keep sampling during world load. Dropping the renderer must not reset OS pressure.
		if (mc.level == null && mc.getSingleplayerServer() == null) {
			DhGroundMemoryGuard.clear();
		} else if (DhGroundMemoryGuard.tick(System.nanoTime(), DhGroundFrameClock.lastWhole(), DhGroundFrameClock.wholeMedian())) {
			if (DhGroundMemoryGuard.critical()) RadarAddonMod.LOGGER.warn("[FarMeshMemory] {}", DhGroundMemoryGuard.status());
			else RadarAddonMod.LOGGER.info("[FarMeshMemory] {}", DhGroundMemoryGuard.status());
		}
		DhPoiClient.tick(mc);
		// Native/off never enters the old terrain/object pipeline, including its rough-box fallback.
		// Cleanup belongs to the transition; repeatedly clearing each tick would churn shared cloud resources.
		if (!DhGroundConfig.legacyTerrain() || mc.level == null || mc.player == null) {
			stopLegacy(mc);
			if (mc.player != null) DhGroundSelfCheck.clientTick(mc);
			return;
		}
		legacyActive = true;
		if (!planetRadiusChecked && mc.player != null) planetRadiusChecked = DhGroundConfig.migratePlanetRadius();
		DhGroundMesh.fallBack();
		// (FM2-0 bench 11-24: the self-check runs its course mesh on or off (case A: DH only); it was only ticked with the mesh on, so
		// with it off it never ended and never wrote its file)
		if (mc.player != null) DhGroundSelfCheck.clientTick(mc);
		// FAR-MESH (a sample, off by default): this mod's own far surface instead of Distant Horizons' boxes; needs no DH
		if (mc.level != null && mc.player != null && DhGroundConfig.client() && DhGroundMesh.on()) {
			if (level != null) drop();
			Camera camera = mc.gameRenderer.getMainCamera();
			long t0 = System.nanoTime();
			DhGroundMesh.tick(mc, camera.isInitialized() ? camera.getPosition() : mc.player.position(), t0);
			DhGroundObjectClient.tick(mc, camera.isInitialized() ? camera.getPosition() : mc.player.position());
			DhGroundSelfCheck.tickTime(System.nanoTime() - t0);
			return;
		}
		DhGroundObjectClient.tick(mc, mc.player == null ? Vec3.ZERO : mc.player.position());
		if (mc.level == null || mc.player == null || !DhGroundConfig.client() || !ModList.get().isLoaded("distanthorizons")) {
			if (level != null) drop();
			return;
		}
		if (mc.level != level) {
			drop();
			level = mc.level;
			world = level.dimension().location().hashCode();
		}
		tick++;
		if (dhLevel == null) {
			if (tick % 20 != 0) return;
			Object found = DhGroundDraw.level(level);
			if (found == null) return;
			dhLevel = found;
			if (!saidOn) {
				saidOn = true;
				RadarAddonMod.LOGGER.info("[DhGround] Distant Horizons found: flying faster than {} blocks a second, the ground ahead is drawn as rough blocks where there is nothing yet", DhGroundConfig.minSpeed());
			}
		}
		long now = System.nanoTime();
		done(now);
		regroup(now);
		Camera camera = mc.gameRenderer.getMainCamera();
		Vec3 at = camera.isInitialized() ? camera.getPosition() : mc.player.position();
		MOTION.add(now, at.x, at.z);
		if (tick % 10 == 0) sweep(now, at.x, at.z, mc.options.getEffectiveRenderDistance());
		if (tick % 20 == 0) {
			watch(now);
			RATE.sample(now, asked, answered, drawn, takenAway, dhHas, groupsAdded, groupsRemoved);
		}
		if (tick % 200 == 0) summary(now);
		if (MOTION.speed() < DhGroundConfig.minSpeed() || (tick & 1) != 0) return;
		// (a world with a roof has no ground in this sense, and the server would not answer: see DhGroundMaker)
		if (level.dimensionType().hasCeiling() || !QUIET.may(now)) return;
		double[] ahead = new double[DhGroundTile.BLOCK_TIERS], half = new double[DhGroundTile.BLOCK_TIERS];
		for (int t = 0; t < DhGroundTile.BLOCK_TIERS; t++) {
			ahead[t] = DhGroundConfig.tierAhead(t);
			half[t] = DhGroundConfig.tierHalf(t);
		}
		long[] lane = DhGroundLane.tiers(at.x, at.z, MOTION.vx, MOTION.vz, ahead, half);
		// (DH-B2-P2: what another tier covers now goes, once what covers it is drawn: see replace)
		if (tick % 10 == 0) {
			java.util.HashSet<Long> wanted = new java.util.HashSet<>(lane.length * 2);
			for (long key : lane) wanted.add(key);
			replace(wanted, now);
		}
		long[] ask = new long[DhGroundAskPacket.MOST];
		int asks = 0, looking = 0, owed = 0;
		for (DhGroundShown s : TILES.values()) {
			if (s.state == DhGroundShown.ASKED) owed++;
			if (s.looking) looking++;
		}
		// (asked of the server whatever Distant Horizons will say: see above)
		for (long key : lane) {
			DhGroundShown s = TILES.get(key);
			if (s == null) {
				// (AIRC review: behind the aircraft a coarse tile is not asked for anew; what is there is only taken away)
				int tier = DhGroundTile.keyTier(key);
				if (tier >= 2 && (DhGroundTile.centre(tier, DhGroundTile.keyX(key)) - at.x) * MOTION.vx + (DhGroundTile.centre(tier, DhGroundTile.keyZ(key)) - at.z) * MOTION.vz < 0) continue;
				if (chunks(key)) {
					chunksThere++;
					TILES.put(key, new DhGroundShown(DhGroundShown.REAL, now));
					continue;
				}
				TILES.put(key, s = new DhGroundShown(DhGroundShown.WANTED, now));
				if (looking < LOOKING) {
					looking++;
					look(key, s);
				}
			}
			if (s.state == DhGroundShown.REAL && now - s.since > REAL_AGAIN) {
				// (what was there may be gone again: chunks behind a low flight are, and nothing says Distant Horizons kept them)
				TILES.remove(key);
				continue;
			}
			boolean again = s.state == DhGroundShown.ASKED && now - s.since > ASK_AGAIN;
			if ((s.state == DhGroundShown.WANTED || again) && asks < ask.length && (again || owed < OWED)) {
				ask[asks++] = key;
				if (!again) owed++;
				s.to(DhGroundShown.ASKED, now);
			}
		}
		if (asks > 0) {
			asked += asks;
			QUIET.asked(now);
			DhGroundNetwork.CHANNEL.sendToServer(new DhGroundAskPacket(java.util.Arrays.copyOf(ask, asks), false));
		}
	}

	private static void stopLegacy(Minecraft mc) {
		if (!legacyActive && level == null) return;
		DhGroundObjectClient.stopDemand(mc);
		if (level != null) drop();
		DhGroundMesh.forget();
		legacyActive = false;
	}

	/** Shared by the command and settings screen. Drawing gates change immediately; caches retire once. */
	static void selectTerrainMode(String mode) {
		DhGroundConfig.setTerrainMode(mode);
		Minecraft mc = Minecraft.getInstance();
		if (!DhGroundConfig.legacyTerrain()) stopLegacy(mc);
		DhPoiClient.tick(mc);
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		Minecraft mc = Minecraft.getInstance();
		DhPoiClient.stop(mc);
		if (!legacyActive && level == null) FarFxDepth.release();
		stopLegacy(mc);
	}

	/**
	 * Distant Horizons has been known not to answer at all (container, 11-18: after a minute of flight its answers
	 * stopped coming for good, with nothing in its log). Whatever waits behind such a call would wait for ever: so a call
	 * that takes too long is interrupted, and if that does not end it either, the thread is left to it and another one
	 * takes over. Nothing that is drawn depends on these answers; what is lost is only that a tile is not taken away as
	 * soon as Distant Horizons has terrain of its own there.
	 */
	private static void watch(long now) {
		long since = lookStarted;
		if (since == 0 || now - since < LOOK_TOO_LONG) return;
		lookGivenUp++;
		Thread t = lookThread;
		if (++lookGivenUpRunning < 2) {
			if (t != null) t.interrupt();
			lookStarted = now;
			return;
		}
		// (it does not come back when interrupted: a new thread, and whatever waited behind it is asked again later)
		lookGivenUpRunning = 0;
		lookStarted = 0;
		if (looker != null) looker.shutdownNow();
		looker = null;
		for (DhGroundShown s : TILES.values()) {
			s.looking = false;
			if (s.state == DhGroundShown.CHECKING) s.to(DhGroundShown.WANTED, now);
		}
	}

	/** What the threads that talk to Distant Horizons have finished. */
	private static void done(long now) {
		long[] d;
		while ((d = DONE.poll()) != null) {
			DhGroundShown s = d[3] == generation ? TILES.get(d[0]) : null;
			if (d[1] == 0) {
				if (d[2] > 0) dhHas++;
				else if (d[2] == 0) dhHasNot++;
				else dhUnknown++;
				if (d[2] >= 0) lookGivenUpRunning = 0;
				if (s == null) continue;
				s.looking = false;
				// (a tile asked about before anything was done for it says what kind of land this is; one asked about again does not)
				if (s.state != DhGroundShown.SHOWN && d[2] >= 0) known = known * 0.95 + (d[2] > 0 ? 0.05 : 0);
				if (d[2] > 0) {
					// (if its boxes are being made this moment, they are dropped when they arrive: see below)
					away(d[0], s);
					s.to(DhGroundShown.REAL, now);
				} else if (s.state == DhGroundShown.CHECKING) s.to(DhGroundShown.WANTED, now);
			} else {
				// a block's group made anew (the old one is taken away already, on the drawing thread)
				DhGroundCell q = d[3] == generation ? CELLS.get(d[0]) : null;
				if (q == null) {
					// (everything was dropped meanwhile: of the world before, taken away by that world's handle)
					if (d[2] >= 0) {
						if (d[3] == generation) remove(d[2]);
						else stale(droppedLevel, d[2]);
					}
					continue;
				}
				q.building = false;
				q.group = d[2];
				if (q.group >= 0) groupsAdded++;
				if (q.boxes.isEmpty() && !q.dirty) {
					if (q.group >= 0) remove(q.group);
					CELLS.remove(d[0]);
				}
			}
		}
		Object[] b;
		while ((b = BUILT.poll()) != null) {
			long key = (Long) b[0];
			@SuppressWarnings("unchecked")
			java.util.List<Object> boxes = (java.util.List<Object>) b[1];
			if (boxes == null) failed++;
			else if (boxes.isEmpty()) {
				nothing++;
				QUIET.groundless(now, true);
			} else {
				drawn++;
				QUIET.groundless(now, false);
			}
			DhGroundShown s = (Integer) b[2] == generation ? TILES.get(key) : null;
			// (swept while it was being made, or of the world before: nothing of it was drawn, nothing to take away)
			if (s == null || s.state != DhGroundShown.BUILDING) continue;
			if (boxes == null) TILES.remove(key);
			else if (boxes.isEmpty()) {
				// (no ground there: nothing drawn, and nothing more to do for it until it is left behind)
				s.looked = Long.MAX_VALUE / 2;
				s.to(DhGroundShown.SHOWN, now);
			} else {
				DhGroundCell q = CELLS.computeIfAbsent(DhGroundGroupRule.cell(key), k -> new DhGroundCell());
				q.boxes.put(key, boxes);
				dirty(q, now);
				s.group = 0;
				s.looked = now;
				s.to(DhGroundShown.SHOWN, now);
			}
		}
	}

	private static void dirty(DhGroundCell q, long now) {
		if (!q.dirty) q.dirtySince = now;
		q.dirty = true;
	}

	/** Every so often: how many tiles wanted in each group are still on their way, and how much of it has chunks loaded. */
	private static void census() {
		for (DhGroundCell q : CELLS.values()) q.pending = 0;
		for (Map.Entry<Long, DhGroundShown> e : TILES.entrySet()) {
			int st = e.getValue().state;
			if (st != DhGroundShown.WANTED && st != DhGroundShown.ASKED && st != DhGroundShown.BUILDING) continue;
			DhGroundCell q = CELLS.get(DhGroundGroupRule.cell(e.getKey()));
			if (q != null) q.pending++;
		}
		for (Map.Entry<Long, DhGroundCell> e : CELLS.entrySet()) {
			// (16 chunks spread over it)
			int side = DhGroundGroupRule.side(e.getKey()) / 16, cx = DhGroundTile.keyX(e.getKey()) * side, cz = DhGroundTile.keyZ(e.getKey()) * side, n = 0;
			for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) if (level.getChunkSource().hasChunk(cx + side / 8 + i * side / 4, cz + side / 8 + j * side / 4)) n++;
			e.getValue().loaded = n / 16.0;
		}
	}

	/**
	 * DH-B2-P1/P2: what Distant Horizons is given, by {@link DhGroundGroupRule}: groups taken away (chunks loaded under them)
	 * or made anew whole, OPS operations a tick at the most, taking away and getting smaller first.
	 */
	private static void regroup(long now) {
		if (CELLS.isEmpty()) return;
		Object dh = dhLevel;
		if (dh == null) return;
		if (tick % 10 == 0) census();
		int ops = 0;
		for (int pass = 0; pass < 2 && ops < DhGroundGroupRule.OPS; pass++) {
			for (Iterator<Map.Entry<Long, DhGroundCell>> it = CELLS.entrySet().iterator(); it.hasNext() && ops < DhGroundGroupRule.OPS; ) {
				Map.Entry<Long, DhGroundCell> e = it.next();
				DhGroundCell q = e.getValue();
				int boxes = q.boxCount();
				boolean drawnNow = q.group >= 0, shrinks = q.dirty && (boxes < q.drawnBoxes || !drawnNow && boxes == 0);
				int what = DhGroundGroupRule.decide(now, drawnNow, q.building, q.dirty, shrinks, q.pending, q.dirtySince, q.loaded, q.awayUntil);
				// (first pass: what takes away; second: what adds)
				boolean takes = what == DhGroundGroupRule.TAKE_AWAY || shrinks;
				if (what == DhGroundGroupRule.NOTHING || (pass == 0) != takes) continue;
				int cost = DhGroundGroupRule.ops(what, drawnNow);
				if (ops + cost > DhGroundGroupRule.OPS && ops > 0) continue;
				ops += cost;
				long key = e.getKey(), old = q.group;
				int g = generation;
				if (what == DhGroundGroupRule.TAKE_AWAY) {
					// (chunks are loaded under most of it: away whole, and not made again for a while; made anew after that)
					loadedAway++;
					if (q.loaded >= DhGroundGroupRule.LOADED) q.awayUntil = now + DhGroundGroupRule.AWAY;
					q.group = -1;
					q.drawnBoxes = 0;
					dirty(q, now);
					remove(old);
					groupsRemoved++;
					continue;
				}
				if (boxes == 0 && !drawnNow) {
					// (nothing in it any more and nothing drawn: forgotten)
					it.remove();
					continue;
				}
				rebuilt++;
				q.dirty = false;
				q.building = true;
				q.drawnBoxes = boxes;
				java.util.List<Object> all = q.all();
				String name = "radaraddon:rough_ground_" + DhGroundTile.keyX(key) + "_" + DhGroundTile.keyZ(key);
				if (old >= 0) {
					takenAway++;
					groupsRemoved++;
				}
				drawer().execute(() -> {
					long made = all.isEmpty() || g != generation ? -1 : DhGroundDraw.group(dh, name, all);
					if (old >= 0 && !DhGroundDraw.remove(dh, old)) notTakenAway.incrementAndGet();
					// Native/off no longer drains the old draw loop. Retire a late group by its original world
					// handle even if the player never enables legacy again; no DH call runs on the main thread.
					Minecraft.getInstance().execute(() -> {
						if (g != generation) { if (made >= 0) stale(dh, made); }
						else DONE.add(new long[] {key, 1, made, g});
					});
				});
			}
		}
	}

	/**
	 * DH-B2-P2: a tile not wanted any more because tiles of another tier are wanted where it is (coarse ones split as one
	 * comes nearer, fine ones under a coarse one after a turn) is taken away: at once when it is not drawn, and when it is,
	 * only once everything that covers it is drawn (or has real ground), so that no hole opens meanwhile.
	 */
	private static void replace(java.util.Set<Long> wanted, long now) {
		for (Iterator<Map.Entry<Long, DhGroundShown>> it = TILES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, DhGroundShown> e = it.next();
			DhGroundShown s = e.getValue();
			if (wanted.contains(e.getKey())) {
				s.unwanted = 0;
				continue;
			}
			int c = cover(e.getKey(), wanted);
			if (c < 0) {
				// (container screenshots 11-23: with only "far behind" to take them away, the tiles left behind stayed for kilometres,
				// 74 groups and 83 000 boxes. In no lane and covered by nothing for UNWANTED, they go; a short wait, for the lane's
				// heading wavers)
				if (s.unwanted == 0) s.unwanted = now;
				else if (now - s.unwanted > UNWANTED) {
					away(e.getKey(), s);
					it.remove();
					leftBehind++;
				}
				continue;
			}
			s.unwanted = 0;
			if (s.state == DhGroundShown.SHOWN && c == 0) continue;
			away(e.getKey(), s);
			it.remove();
			replaced++;
		}
	}

	/** Is this tile drawn (or has real ground)? */
	private static boolean ready(long key) {
		DhGroundShown s = TILES.get(key);
		if (s == null) return false;
		if (s.state == DhGroundShown.REAL) return true;
		if (s.state != DhGroundShown.SHOWN) return false;
		// (in a block whose group is still to be made anew: not on the screen yet)
		DhGroundCell q = s.group >= 0 ? CELLS.get(DhGroundGroupRule.cell(key)) : null;
		return s.group < 0 || q != null && !q.dirty && !q.building && q.group >= 0;
	}

	/** Is the place of this tile covered by wanted tiles of other tiers: 1 all drawn, 0 not all drawn yet, -1 not (wholly) covered. */
	private static int cover(long key, java.util.Set<Long> wanted) {
		for (long p = DhGroundTile.parent(key); p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) if (wanted.contains(p)) return ready(p) ? 1 : 0;
		return below(key, wanted);
	}

	private static int below(long key, java.util.Set<Long> wanted) {
		if (DhGroundTile.keyTier(key) == 0) return -1;
		int r = 1;
		for (int k = 0; k < 4; k++) {
			long c = DhGroundTile.child(key, k);
			int b = wanted.contains(c) ? (ready(c) ? 1 : 0) : below(c, wanted);
			if (b < 0) return -1;
			r = Math.min(r, b);
		}
		return r;
	}

	/** Tiles left far behind are forgotten; drawn ones where chunks have come are taken away, and Distant Horizons is asked now and then whether it has terrain of its own there by now. */
	private static void sweep(long now, double x, double z, int viewChunks) {
		// (blocks: past the far tier's lane and two of its tiles; within the client's own view distance)
		double far = DhGroundConfig.tierAhead(DhGroundTile.BLOCK_TIERS - 1) + 2 * DhGroundTile.size(DhGroundTile.BLOCK_TIERS - 1), near = viewChunks * 16;
		int n = 0;
		// the drawn tiles nearest to where one is that have not been asked about for a while: Distant Horizons makes its own terrain outwards from there
		long[] again = new long[LOOK_A_SWEEP];
		double[] againAway = new double[LOOK_A_SWEEP];
		for (Iterator<Map.Entry<Long, DhGroundShown>> it = TILES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, DhGroundShown> e = it.next();
			DhGroundShown s = e.getValue();
			double away = DhGroundLane.far(e.getKey(), x, z);
			if (away > far) {
				away(e.getKey(), s);
				it.remove();
				continue;
			}
			if (s.state != DhGroundShown.SHOWN) continue;
			if (away <= near && chunks(e.getKey())) {
				chunksThere++;
				away(e.getKey(), s);
				s.to(DhGroundShown.REAL, now);
			} else if (now - s.looked > LOOK_AGAIN) {
				int at = n < LOOK_A_SWEEP ? n++ : -1;
				for (int i = 0; at < 0 && i < LOOK_A_SWEEP; i++) if (againAway[i] > away && (at < 0 || againAway[i] > againAway[at])) at = i;
				if (at >= 0) {
					again[at] = e.getKey();
					againAway[at] = away;
				}
			}
		}
		for (int i = 0; i < n; i++) {
			DhGroundShown s = TILES.get(again[i]);
			s.looked = now;
			if (!s.looking) look(again[i], s);
		}
	}

	/** Are this tile's chunks loaded on the client? Five are looked at (the middle, and one in each corner's eighth); three there, and it is taken to have real ground. */
	private static boolean chunks(long key) {
		int side = DhGroundTile.size(DhGroundTile.keyTier(key)) / 16, cx = DhGroundTile.keyX(key) * side, cz = DhGroundTile.keyZ(key) * side, n = 0;
		int mid = side / 2, lo = side / 8, hi = side * 6 / 8;
		if (level.getChunkSource().hasChunk(cx + mid, cz + mid)) n++;
		if (level.getChunkSource().hasChunk(cx + lo, cz + lo)) n++;
		if (level.getChunkSource().hasChunk(cx + hi, cz + lo)) n++;
		if (level.getChunkSource().hasChunk(cx + lo, cz + hi)) n++;
		if (level.getChunkSource().hasChunk(cx + hi, cz + hi)) n++;
		return n >= 3;
	}

	private static ExecutorService thread(String name) {
		return Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, name);
			t.setDaemon(true);
			t.setPriority(Thread.NORM_PRIORITY - 1);
			return t;
		});
	}

	private static ExecutorService drawer() {
		if (drawer == null) drawer = thread("radaraddon-dh-ground-draw");
		return drawer;
	}

	/** Has Distant Horizons terrain of its own in this tile? (One column, in the middle of it: each asking reads its database.) */
	private static void look(long key, DhGroundShown s) {
		s.looking = true;
		Object dh = dhLevel;
		int tier = DhGroundTile.keyTier(key), g = generation, x = (int) Math.floor(DhGroundTile.centre(tier, DhGroundTile.keyX(key))), z = (int) Math.floor(DhGroundTile.centre(tier, DhGroundTile.keyZ(key)));
		if (looker == null) looker = thread("radaraddon-dh-ground-look");
		looker.execute(() -> {
			if (g != generation) return;
			// (an interrupt meant for the call before this one)
			Thread.interrupted();
			lookThread = Thread.currentThread();
			lookStarted = System.nanoTime();
			int answer;
			try {
				answer = DhGroundDraw.hasData(dh, x, z);
			} finally {
				lookStarted = 0;
			}
			Minecraft.getInstance().execute(() -> {
				if (g == generation) DONE.add(new long[] {key, 0, answer, g});
			});
		});
	}

	/** The server's answer (client thread). */
	static void tiles(DhGroundTilesPacket m) {
		if (!DhGroundConfig.legacyTerrain()) return;
		if (DhGroundMesh.on()) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null && m.world == mc.level.dimension().location().hashCode()) DhGroundMesh.accept(m.tiles);
			return;
		}
		if (level == null || dhLevel == null || m.world != world) return;
		long now = System.nanoTime();
		Object dh = dhLevel;
		int g = generation;
		Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		ConcurrentHashMap<Integer, DhGroundLook> worldLooks = LOOKS;
		QUIET.answered();
		for (DhGroundTile t : m.tiles) {
			answered++;
			DhGroundShown s = TILES.get(t.key());
			if (s == null || s.state != DhGroundShown.ASKED) continue;
			s.tile = t;
			s.to(DhGroundShown.BUILDING, now);
			drawer().execute(() -> {
				if (g != generation) return;
				DhGroundLook[] looks = new DhGroundLook[t.biomes.length];
				for (int i = 0; i < looks.length; i++) {
					int id = t.biomes[i];
					looks[i] = worldLooks.computeIfAbsent(id, k -> DhGroundLook.of(biomes, k));
				}
				// (only the boxes: they are drawn with their block's group, see regroup)
				Object boxes = DhGroundDraw.boxes(t, looks);
				Minecraft.getInstance().execute(() -> {
					if (g == generation) BUILT.add(new Object[] {t.key(), boxes, g});
				});
			});
		}
	}

	private static void away(long key, DhGroundShown s) {
		if (s.group >= 0) {
			DhGroundCell q = CELLS.get(DhGroundGroupRule.cell(key));
			if (q != null && q.boxes.remove(key) != null) dirty(q, System.nanoTime());
		}
		s.group = -1;
		s.tile = null;
	}

	private static void remove(long group) {
		Object dh = dhLevel;
		if (dh == null) return;
		takenAway++;
		drawer().execute(() -> {
			if (!DhGroundDraw.remove(dh, group)) notTakenAway.incrementAndGet();
		});
	}

	/** A group of a world that has been dropped: taken away through that world's handle, if Distant Horizons still has the world. */
	private static void stale(Object dh, long group) {
		if (dh == null) return;
		drawer().execute(() -> {
			if (!DhGroundDraw.remove(dh, group)) goneWithWorld.incrementAndGet();
		});
	}

	/** Another world, or none: nothing of what there was is for it. */
	private static void drop() {
		// (through the handle of the world that is being left: Distant Horizons may have let go of that world already, and of everything drawn in it)
		Object was = dhLevel;
		// (DH-B2-P2 render: what is drawn is the blocks' groups; a block being made anew comes back with the old generation and is taken away then)
		for (DhGroundCell q : CELLS.values()) {
			if (q.group >= 0) {
				takenAway++;
				stale(was, q.group);
			}
		}
		CELLS.clear();
		BUILT.clear();
		TILES.clear();
		// (what was finished but not yet taken note of: boxes among it are taken away too)
		long[] d;
		while ((d = DONE.poll()) != null) if (d[1] == 1 && d[2] >= 0) stale(was, d[2]);
		droppedLevel = was;
		LOOKS = new ConcurrentHashMap<>();
		MOTION.forget();
		known = 0;
		QUIET.forget();
		RATE.forget();
		lookGivenUpRunning = 0;
		generation++;
		level = null;
		dhLevel = null;
	}

	private static int drawnBoxes() {
		int n = 0;
		for (DhGroundCell q : CELLS.values()) if (q.group >= 0) n += q.drawnBoxes;
		return n;
	}

	private static int groups() {
		int n = 0;
		for (DhGroundCell q : CELLS.values()) if (q.group >= 0) n++;
		return n;
	}

	/** DH-B2-P0: one line in the log every ten seconds, while flying fast or while anything was asked or drawn. */
	private static void summary(long now) {
		if (!DhGroundConfig.logSummary()) return;
		boolean busy = MOTION.speed() >= DhGroundConfig.minSpeed() || asked != loggedAsked || drawn != loggedDrawn;
		loggedAsked = asked;
		loggedDrawn = drawn;
		if (!busy) return;
		int owed = 0, shown = 0;
		int[] byTier = new int[DhGroundTile.TIERS];
		for (Map.Entry<Long, DhGroundShown> e : TILES.entrySet()) {
			DhGroundShown s = e.getValue();
			if (s.state == DhGroundShown.ASKED) owed++;
			else if (s.state == DhGroundShown.SHOWN && s.group >= 0) {
				shown++;
				byTier[DhGroundTile.keyTier(e.getKey())]++;
			}
		}
		double[] r = RATE.perSecond();
		String why = level != null && level.dimensionType().hasCeiling() ? "; a world with a roof: nothing asked" : QUIET.quiet(now) ? "; not asking: no answers (or none with ground) for 10 s" : "";
		RadarAddonMod.LOGGER.info(String.format(Locale.ROOT, "[DhGround] %.0f b/s; a second over 10 s: asked %.1f, answered %.1f, drawn %.1f, taken away %.1f, DH had terrain %.1f; now drawn %d (by tier 64/128/256/512: %d/%d/%d/%d) in %d groups (%d boxes; a second over 10 s %.1f added, %.1f taken away; %d taken away for chunks loaded), owed by the server %d; groups made anew %d; silent %d times; DH gave up %d; DH-known %.0f%%%s",
			MOTION.speed(), r[0], r[1], r[2], r[3], r[4], shown, byTier[0], byTier[1], byTier[2], byTier[3], groups(), drawnBoxes(), r[5], r[6], loadedAway, owed, rebuilt, QUIET.silences, lookGivenUp, known * 100, why));
	}

	@SubscribeEvent
	public static void onCommands(RegisterClientCommandsEvent e) {
		var modes = Commands.literal("radar_dhview").executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal(DhPoiClient.status()), false);
			return 1;
		});
		for (String mode : new String[] {"native", "legacy", "off"}) {
			modes.then(Commands.literal(mode).executes(c -> {
				selectTerrainMode(mode);
				c.getSource().sendSuccess(() -> Component.literal(DhPoiClient.status()), false);
				return 1;
			}));
		}
		modes.then(Commands.literal("status").executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal(DhPoiClient.status()), false);
			return 1;
		}));
		e.getDispatcher().register(modes);
		e.getDispatcher().register(Commands.literal("radar_dhground_client").executes(c -> {
			c.getSource().sendSuccess(() -> Component.literal(status()), false);
			return 1;
		}));
	}

	public static String status() {
		if (!DhGroundConfig.legacyTerrain()) return DhPoiClient.status();
		if (DhGroundMesh.on()) return DhPoiClient.status() + "; " + DhGroundMesh.status();
		if (!ModList.get().isLoaded("distanthorizons")) return "[DhGround] Distant Horizons is not installed: nothing is drawn";
		if (!DhGroundConfig.client()) return "[DhGround] off (client.enabled = false)";
		int[] n = new int[7];
		int bare = 0, lookingNow = 0;
		int[] byTier = new int[DhGroundTile.TIERS];
		for (Map.Entry<Long, DhGroundShown> e : TILES.entrySet()) {
			DhGroundShown s = e.getValue();
			if (s.state == DhGroundShown.SHOWN && s.group >= 0) byTier[DhGroundTile.keyTier(e.getKey())]++;
			if (s.looking) lookingNow++;
			if (s.state == DhGroundShown.SHOWN && s.group < 0) bare++;
			else n[s.state]++;
		}
		String p = DhGroundDraw.problem();
		if (level != null && level.dimensionType().hasCeiling()) p = "a world with a roof: nothing is asked here" + (p.isEmpty() ? "" : "; " + p);
		else if (QUIET.quiet(System.nanoTime())) p = "the server answered nothing for " + DhGroundQuiet.WINDOW / 1_000_000_000L + " s, or nothing with ground in it: not asking for " + DhGroundQuiet.QUIET / 1_000_000_000L + " s" + (p.isEmpty() ? "" : "; " + p);
		return String.format(Locale.ROOT, "[DhGround] %s; %.0f blocks a second (from %d on); tiles now: drawn %d, without ground %d, real ground there %d, asked of the server %d, to be asked %d, being looked at %d, being made %d; in all: drawn %d, taken away %d (Distant Horizons would not %d times; %d had gone with their world), asked %d, answered %d (%d with no ground), failed %d; Distant Horizons had terrain of its own %d times, none %d, could not say %d (gave up waiting %d times); chunks were there %d times; land Distant Horizons knows %.0f%%; drawn by tier (64/128/256/512) %d/%d/%d/%d, replaced by another tier %d, left behind %d; groups %d (made anew %d, %d boxes); lane %.1f/%.1f/%.1f/%.1f km ahead%s",
			dhLevel == null ? "waiting for Distant Horizons" : "on", MOTION.speed(), DhGroundConfig.minSpeed(), n[DhGroundShown.SHOWN], bare, n[DhGroundShown.REAL], n[DhGroundShown.ASKED], n[DhGroundShown.WANTED], lookingNow, n[DhGroundShown.BUILDING], drawn, takenAway, notTakenAway.get(), goneWithWorld.get(), asked, answered, nothing, failed, dhHas, dhHasNot, dhUnknown, lookGivenUp, chunksThere, known * 100, byTier[0], byTier[1], byTier[2], byTier[3], replaced, leftBehind, groups(), rebuilt, drawnBoxes(), DhGroundConfig.tierAhead(0) / 1000, DhGroundConfig.tierAhead(1) / 1000, DhGroundConfig.tierAhead(2) / 1000, DhGroundConfig.tierAhead(3) / 1000, p.isEmpty() ? "" : "; " + p);
	}
}

