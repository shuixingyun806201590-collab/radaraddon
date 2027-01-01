package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundAskPacket;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundRings;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * FAR-MESH (PL-025 7d/7e, a sample; off by default, /radar_farmesh): the rough ground far about the camera drawn by this mod
 * itself, as one sloped surface, ring by ring ({@link DhGroundRings}; the same tiles from the server as the boxes, up to nine
 * tiers), behind everything else.
 * <p>
 * How it is drawn: right after the sky (RenderLevelStageEvent AFTER_SKY), with a projection of its own whose far plane is past
 * the rings (the game's ends at the render distance), in buffers of its own (one a tier), and then the depth buffer is cleared:
 * whatever is drawn after it, Distant Horizons' far terrain and the real chunks, is drawn over it, with no need to ask Distant
 * Horizons where it has terrain. A vertex is the middle of a cell (the tile's extra row joins it to its neighbours of the same
 * tier); between tiers, skirts hang down from the tile edges to hide the cracks. Colour by biome, lit by the slope, with fog
 * into the sky's colour by distance (shader far_mesh). The two nearest tiers get bumps and flecks of their own (meshDetail).
 * The finest tiers are left out the higher the camera is.
 * <p>
 * Not with a shader pack (Oculus): it is not drawn then, said once. Client thread only (ticks and rendering).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundMesh {
	/** Tiles had; read by the filling thread too (⑥ Fable 11-23: the render thread hands a tier over, it does not gather it). */
	private static final Map<Long, DhGroundTile> HAVE = new java.util.concurrent.ConcurrentHashMap<>();
	/** Tiles let go whose colour block waits for their tier's buffer to be replaced (render thread). */
	private static final Set<Long> RELEASE_LATER = new HashSet<>();
	private static final float[] HAZE = new float[3];
	/** Seamless LOD 3 (Fable 11-24): when each tile first went live (tenths of a second, wrapped at 32000), and each tier's buffer. */
	static final java.util.concurrent.ConcurrentHashMap<Long, Integer> FIRST_LIVE = new java.util.concurrent.ConcurrentHashMap<>();
	private static final int[] LIVE_AT = new int[DhGroundTile.TIERS];

	/**
	 * meshArtLight (Fable 11-24 item 2): the frame's sun (or moon, below the horizon) in view space, its colour by its height
	 * (warm and weaker low, none under the horizon but the moon's little blue) and the rain; the sky's light the fog's colour
	 * times the vanilla sky's brightness. Noon on flat land comes to about 1, as the baked light's 0.93 to 1.
	 */
	/** The frame's sun (or the moon, below the horizon) in view space and its colour: SunDir, SunColour (art: meshArtLight and the water's glint). */
	private static void sunNow(ShaderInstance shader, RenderLevelStageEvent e, float dry) {
		float partial = e.getPartialTick();
		double th = 2 * Math.PI * level.getTimeOfDay(partial);
		sunSideX = (float) -Math.sin(th);
		float up = (float) Math.cos(th);
		org.joml.Vector3f dir = new org.joml.Vector3f((float) -Math.sin(th), up, 0f);
		boolean moon = up < -0.05f;
		if (moon) dir.negate();
		new Matrix4f(e.getPoseStack().last().pose()).transformDirection(dir).normalize();
		float h = Math.abs(up), warm = 1f - smoothf(0.0f, 0.4f, h), above = smoothf(-0.05f, 0.12f, moon ? -up : up);
		// (sky5 11-24: rock nearly black at dusk with 0.45 of sky light: vanilla's ground is far brighter then; more of the light is the sky's)
		float k = moon ? 0.10f * above : 0.42f * above * (0.35f + 0.65f * dry) * (1f - 0.2f * warm);
		shader.safeGetUniform("SunDir").set(dir.x, dir.y, dir.z);
		if (moon) shader.safeGetUniform("SunColour").set(k * 0.8f, k * 0.9f, k * 1.1f);
		else shader.safeGetUniform("SunColour").set(k, k * (0.97f - warm * 0.22f), k * (0.92f - warm * 0.40f));
	}

	private static void artLight(ShaderInstance shader, RenderLevelStageEvent e, float[] fog, float dry) {
		float partial = e.getPartialTick();
		sunNow(shader, e, dry);
		float sky = level.getSkyDarken(partial), fogLum = 0.2126f * fog[0] + 0.7152f * fog[1] + 0.0722f * fog[2];
		float a = (0.25f + 0.40f * sky) / Math.max(0.05f, fogLum);
		shader.safeGetUniform("FarLight").set(1f, fog[0] * a, fog[1] * a, fog[2] * a);
	}

	private static float smoothf(float a, float b, float x) {
		float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** This frame's sunrise / sunset glow (0 none .. 1), by the weather: the sky's own treatment as the freeze had it (V8). */
	static float SUNSET_GLOW;
	/** The cloud pattern's place this frame (FarCloud.xy): the far clouds (DhGroundMeshClouds) use the same, so clouds and shadows agree. */
	static float CLOUD_X, CLOUD_Z, CLOUD_MACRO_X, CLOUD_MACRO_Z;

	/** The vanilla sky's sunrise / sunset glow strength now (its colour's alpha, 0 none). */
	private static float sunsetGlow(float partial) {
		float[] c = level.effects().getSunriseColor(level.getTimeOfDay(partial), partial);
		return c == null ? 0f : Math.max(0f, Math.min(1f, c[3]));
	}

	static int fadeNow() {
		return (int) fadeClock();
	}

	/**
	 * The fade's clock, tenths of a second wrapped at 32000: the wall clock; on the bench (-Dradaraddon.fadeFrameClock=true, its
	 * frames far apart) frames drawn / 6, each frame a 60th of a second, that a fade is seen over its frames as at 60 fps.
	 */
	static double fadeClock() {
		return FRAME_CLOCK ? (frames / 6.0) % 32000 : (System.nanoTime() / 100_000_000L) % 32000;
	}

	private static final boolean FRAME_CLOCK = Boolean.getBoolean("radaraddon.fadeFrameClock");
	private static long frames;
	/** meshArt round 3 (Fable): the bright band about the horizon, the fog's colour lifted BAND_LIFT times (user 11-24: not toward white), capped. */
	private static final float[] BAND = new float[3];
	/** The band without the sunset's restore (BAND has it): away from the sun the band is this (sky5r 11-24: 2.5 times vanilla facing east at dusk). */
	private static final float[] BAND_BASE = new float[3];
	/** The sun's side, in world x (+1 east .. -1 west): the sunset's restore of the band only on that side, as vanilla's glow. */
	static float sunSideX;
	/** (sky5 11-24: the band 1.30 times the vanilla horizon at noon and dusk with 1.15 here: the fog colour is already over the vanilla 0-3 degrees; now none) */
	private static final float BAND_LIFT = 1.0f;
	/** Render-thread membership for the request scan. The cover worker reads HAVE's concurrent key view. */
	private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet REQUEST_HAVE = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
	private static final int OWED = 256;
	private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap ASKED = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap(OWED);
	private static LongOpenHashSet wanted = new LongOpenHashSet();
	/**
	 * The tiles above the wanted ones (split into them), and the tiles drawn: a wanted one there is, or, until all of a split
	 * tile's place is there in finer tiles, that tile itself if it is still had (user 11-23: low and fast, the finest tier
	 * could not keep up, the coarser tile it replaces was dropped already: void between the real chunks and the mesh).
	 */
	private static LongOpenHashSet split = new LongOpenHashSet();
	// Render-thread membership probes must not box every parent/child. The cover
	// worker freezes its original traversal order so part submission does not change.
	private static LongLinkedOpenHashSet drawn = new LongLinkedOpenHashSet();
	private static volatile DhGroundColourDemand colourDemand=new DhGroundColourDemand(Set.of(),Set.of());
	private static final boolean CANCEL_COLOUR=!Boolean.getBoolean("radar.farmesh.opt.noCancelColour");
	private static final int[] CANCELLED_COLOUR=new int[0];
	private static long cancelledColours;
	/** The tiles in each tier's buffer on the GPU now (DhGroundCover: a tile leaves only once its place is live in others). */
	private static final LongOpenHashSet[] LIVE_KEYS = new LongOpenHashSet[DhGroundTile.TIERS];
	/** Each tier's parts drawn now, and those of its next build going up (swapped in once all are up: no part old, part new). */
	@SuppressWarnings("unchecked")
	private static final java.util.List<DhGroundMeshPart>[] LIVE = new java.util.List[DhGroundTile.TIERS], STAGING = new java.util.List[DhGroundTile.TIERS];
	/** Tiles a part (about 100 quads a tile: 16 tiles some 150 KB), so one upload stays small (round 6: 48 tiles, 8 ms at most). */
	private static final int PART_TILES = 16;
	/** Builders whose buffers went up, for the filling thread again (a builder's memory is never given back: they are kept, not made anew). */
	private static final java.util.concurrent.ConcurrentLinkedQueue<BufferBuilder> FREE = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static final double[][] ORIGIN = new double[DhGroundTile.TIERS][];
	private static final boolean[] DIRTY = new boolean[DhGroundTile.TIERS];
	private static final int[] VERTICES = new int[DhGroundTile.TIERS];
	private static final Map<Integer, DhGroundLook> LOOKS = new java.util.concurrent.ConcurrentHashMap<>();
	/** AIRC review 11-23: buffers are filled on a thread of their own, the render thread only uploads (budget 2 ms a frame). */
	private static final boolean[] BUILDING = new boolean[DhGroundTile.TIERS];
	/** From the filling thread, a part each: {tier, RenderedBuffer (null: the tier has nothing), origin double[], quads, generation, ns spent, BufferBuilder, parts, tile keys}. */
	private static final DhGroundCountedQueue<Object[]> READY = new DhGroundCountedQueue<>();
	private static java.util.concurrent.ExecutorService filler;
	private static volatile int generation;
	// Publish only within the generation that owns the rendered buffer. Never hold this gate during GL or mesh building.
	private static final Object READY_GATE = new Object();
	private static VertexBuffer disk;
	private static net.minecraft.client.renderer.texture.DynamicTexture white, diskTex;
	private static long uploads, uploadNanos, uploadMost, swaps, swapNanos, swapMost, redraws, redrawNanos, redrawMost;
	/** The tiles drawn are to be worked out again (once a frame at most, before the tiers are filled; DhGroundCover). */
	private static boolean redrawSoon;
	private static long lastRedraw;
	private static final long REDRAW_EVERY = 100_000_000L;
	private static ClientLevel level;
	private static int worldFrames;
	private static long worldParts;
	private static final DhGroundBaseBudget BASE = new DhGroundBaseBudget();
	private static int tick, from, top;
	private static long asked, answered, rebuilds, rebuildNanos, rebuildMost, draws, lateDropped, pruned;
	/** Tiles ever asked for (for /radar_farmesh holes: never asked vs asked and not come); cleared with the rest. */
	// Diagnostic membership only; avoid boxed Long nodes and HashSet bucket collisions.
	private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet EVER_ASKED = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
	private static boolean saidShader;
	private static final long ASK_AGAIN = 4_000_000_000L;
	// Experimental: never trade proven V4e.1 cruise throughput for unmeasured pacing by default.
	private static final boolean FLIGHT_GUARD = Boolean.getBoolean("radar.farmesh.opt.flightGuard")
		&& !Boolean.getBoolean("radar.farmesh.opt.noFlightGuard");
	private static boolean lowCruise, cruisePressure;
	/** Visibility policy is independent of optional request/upload pacing. */
	private static final DhGroundNearBackfill NEAR_BACKFILL = new DhGroundNearBackfill();
	private static boolean nearBackfillFrame;
	private static long requestHeld, duplicateAnswers, cruisePacedFrames, buildHeld, flushSlow, flushMaxNs;
	private static int cruiseBuildLane, peakColourPending;
	private static int colourPending() { return COLOURING.size(); }

	private DhGroundMesh() {
	}

	/** A world with open ground under a sky: no roof, and not the End (its ground is islands in the void). */
	static boolean groundWorld(ClientLevel l) {
		return l != null && !l.dimensionType().hasCeiling() && l.dimension() != net.minecraft.world.level.Level.END && !(l == level && groundless);
	}

	/**
	 * Fable 11-24, other worlds (a mod's, no roof): drawn only where the server can work the ground out (a noise generator with a
	 * sea); it answers nothing anywhere else. So: asked GROUNDLESS_ASKS tiles or more in this world and none answered within
	 * GROUNDLESS_AFTER of the first ask, and the mesh (and its fog disk) quits for this world.
	 */
	private static boolean groundless;
	private static long worldAsked, worldAnswered, worldFirstAsk;
	private static long groundRetry;
	private static final int GROUNDLESS_ASKS = 64;
	private static final long GROUNDLESS_AFTER = 10_000_000_000L;

	private static void groundlessCheck(long now) {
		if (groundless || worldAnswered > 0 || worldAsked < GROUNDLESS_ASKS || now - worldFirstAsk < GROUNDLESS_AFTER) return;
		groundless = true;
		groundRetry = now + 20_000_000_000L;
		RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH paused while awaiting the first terrain tile ({} requested)", worldAsked);
	}

	/**
	 * The mesh is drawn: switched on, and no shader pack in use. With one (PL-025 §8 ②A, Fable 11-23), the boxes Distant
	 * Horizons draws stand in (DH and Iris work together, the pack shades them); the mesh does not go through the pack's
	 * pipeline yet (card 2026-11-24-farmesh-shaderpack-plan, B).
	 */
	public static boolean on() {
		return DhGroundConfig.legacyTerrain() && DhGroundConfig.mesh() && (!shaderPack() || DhGroundConfig.meshWithShaders());
	}

	/** Client tick: switched on but a shader pack came on: what the mesh had is let go (once), said in the log. */
	private static boolean migratedHere;

	static void fallBack() {
		if (!DhGroundConfig.legacyTerrain()) return;
		// (bench B 11-25: the file was brought up to its new defaults only when the server was first asked for a tile; with a
		// shader pack on and meshWithShaders still off from an older file no tile is ever asked, so it stayed off for good. Once
		// a session, in a world, on the client too; nothing done when it is up to date)
		if (!migratedHere && Minecraft.getInstance().level != null) {
			migratedHere = true;
			String m = DhGroundConfig.migrate();
			if (!m.isEmpty()) RadarAddonMod.LOGGER.info("[DhGround] config brought up to its new defaults (client):{}", m);
		}
		ClientLevel cl = Minecraft.getInstance().level;
		boolean mesh = DhGroundConfig.mesh(), pack = mesh && shaderPack();
		boolean now = pack && !DhGroundConfig.meshWithShaders();
		// The pack and built-in clouds share WetGroundMap. Releasing an inactive
		// pack each tick tears down the built-in renderer's live texture.
		boolean afterPack = pack && !now && cl != null;
		boolean composite = mesh && !pack && cl != null && groundWorld(cl) && DhGroundComposite.requested();
		if (usingAfterPack && !afterPack) DhGroundMeshAfterPack.release();
		if (usingComposite && !composite) DhGroundComposite.release();
		usingAfterPack = afterPack;
		usingComposite = composite;
		if (now && !fellBack) {
			fellBack = true;
			forget();
			RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: a shader pack is in use; the boxes (Distant Horizons) are drawn instead until it is off");
			// (user 11-24: "with BSL on, mesh on and off are the same": said in the chat too, once)
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null) mc.player.displayClientMessage(Component.literal(PACK_NOTE), false);
		}
		if (!now) fellBack = false;
	}

	private static boolean fellBack, usingAfterPack, usingComposite;
	/** Said when a shader pack keeps the mesh from being drawn (user 11-24). */
	static final String PACK_NOTE = "[DhGround] FAR-MESH: a shader pack is on and the mesh is NOT drawn (meshWithShaders = off); Distant Horizons' boxes stand in. To draw it with the pack: set meshWithShaders = after in config/radaraddon-dhground.toml (光影开启，网格未画：meshWithShaders=off)";

	/** Client tick, when the mesh is on (DhGroundClient hands over); timed for the frame clock. */
	static void tick(Minecraft mc, Vec3 cam, long now) {
		long t0 = DhGroundFrameClock.start();
		try {
			tick0(mc, cam, now);
		} finally {
			DhGroundFrameClock.end(DhGroundFrameClock.TICK, t0);
		}
	}

	// Atlas layout is embedded in live vertex UVs; a slot-mode change requires a full generation reset.
	private static boolean atlasSlots, atlasUpgraded, atlasPolished;
	private static boolean atlasModeMatches() { return atlasSlots == DhGroundMeshColours.slots() && atlasUpgraded == DhGroundConfig.meshVisualUpgrade() && atlasPolished == DhGroundConfig.meshPolish(); }
	private static void tick0(Minecraft mc, Vec3 cam, long now) {
		if (mc.level != level || !atlasModeMatches()) {
			forget();
			atlasSlots = DhGroundMeshColours.slots();
			atlasUpgraded = DhGroundConfig.meshVisualUpgrade();
			atlasPolished = DhGroundConfig.meshPolish();
			level = mc.level;
		}
		if (!groundWorld(level)) {
			if (!DhGroundMemoryGuard.critical() && groundless && level != null && now >= groundRetry) {
				groundRetry = now + 20_000_000_000L;
				int tier = 0, size = DhGroundTile.size(tier);
				int x = (int)Math.floor(cam.x / size), z = (int)Math.floor(cam.z / size);
				DhGroundNetwork.CHANNEL.sendToServer(new DhGroundAskPacket(
					new long[]{DhGroundTile.key(tier,x,z)},true,cam.x,cam.y,cam.z,wayX,wayZ));
			}
			return;
		}
		DhGroundProxies.tick(level, cam, now, LOOKS::get);
		NEAR_BACKFILL.update(level, mc.getCameraEntity(), cam.x, cam.y, cam.z, now, DhGroundFlightRadius.active());
		tick++;
		lowCruise = FLIGHT_GUARD && DhGroundUploadPacer.lowCruise(cam.y-level.getSeaLevel(), Math.hypot(wayX,wayZ),lowCruise);
		cruisePressure = DhGroundUploadPacer.cruisePressure(lowCruise,DhGroundFrameClock.lastWhole(),DhGroundFrameClock.wholeMedian(),colourPending());
		peakColourPending = Math.max(peakColourPending,colourPending());
		// Refresh the priority cut sooner when a stall carries the camera
		// across a whole preview cell. Do not recompute during stationary ticks.
		boolean changedBudget = BASE.update(now, DhGroundMemoryGuard.critical());
		if (changedBudget) {
			for (int t=0;t<DIRTY.length;t++) if (LIVE_KEYS[t]!=null || BUILDING[t]) DIRTY[t]=true;
			redrawSoon=true;
		}
		if (changedBudget) RINGS.invalidate();
		boolean updateRings = changedBudget || wanted.isEmpty() || tick % 10 == 0 || ((tick & 1) == 0 && lastCam != null
				&& Math.max(Math.abs(cam.x - lastCam.x), Math.abs(cam.z - lastCam.z)) >= 128);
		if (RINGS.ready() || updateRings && !RINGS.busy()) {
			long r0 = System.nanoTime();
			rings(cam, r0, updateRings);
			DhGroundFrameClock.sub(DhGroundFrameClock.RINGS, System.nanoTime() - r0);
		}
		if (tick % 40 == 0 && DhGroundConfig.meshHoleLog()) holes(cam, false);
		// Catch-up ticks cannot each spend another frame's request budget.
		if (worldAsked == 0 || (tick & 1) == 0) askDue = true;
		if (!DhGroundMemoryGuard.critical()) groundlessCheck(now);
		// (tiles coloured but nothing has taken them in for 5 s: the render stage that does it not reached; said once a minute)
		if (!COLOURED.isEmpty() && now - colourCallAt > 5_000_000_000L && now - stallSaidAt > 60_000_000_000L) {
			stallSaidAt = now;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: {} tiles coloured and waiting, none taken in for {} s (frames {}, shader pack {}, after-pack frames {}, shadow-pass skips {}, composite {})", COLOURED.size(), (now - colourCallAt) / 1_000_000_000L, frames, shaderPack(), DhGroundMeshAfterPack.frames, DhGroundMeshAfterPack.shadowSkips, DhGroundComposite.status());
		}
		// (FM2-1b: true columns laid into the tiles; DhGroundMeshTruth)
		if (!DhGroundMemoryGuard.critical() && DhGroundConfig.meshTruthHeights() && on()) {
			DhGroundTruthClient.camera(cam.x, cam.z);
			DhGroundMeshTruth.tick(level.dimension().location().hashCode(), top);
		}
		// (L1: Distant Horizons' stored columns past the loaded chunks, offered to the same; DhGroundL1Feed)
		if (!ISOLATE_DH_L1 && DhGroundMemoryGuard.pressure() == 0 && DhGroundConfig.meshTruthHeights() && DhGroundL1Feed.dhDataNow() && on()) DhGroundL1Feed.tick(level.dimension().location().toString(), level.dimension().location().hashCode(), cam.x, cam.z, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16, LAND_PACER && (System.nanoTime() < landingUntil || System.nanoTime() < recoveryUntil || DhGroundFrameClock.lastWhole() > 80_000_000L), level.dimension() == net.minecraft.world.level.Level.OVERWORLD && cam.y-level.getSeaLevel()>8000 && !shaderPack(), LAND_PACER && (lowCruise || DhGroundUploadPacer.limitedDh(DhGroundFrameClock.lastWhole(), DhGroundFrameClock.wholeMedian())));
		else DhGroundL1Feed.suspend();
	}

	// Exact-input cache: never round camera coordinates or change the ring boundary.
	private static final boolean RING_REUSE = !Boolean.getBoolean("radar.farmesh.opt.noRingReuse");
	private static final DhGroundRingPlanner RINGS = new DhGroundRingPlanner();
	private static DhGroundRingPlanner.Plan ringPlan;
	private static int ringCells;
	private static long ringReuseHits;
	private static boolean prunePending = true;
	// One immutable snapshot for the current membership, shared only with the single ring job.
	private static LongOpenHashSet ringSnapshot;

	private static void pruneTiles(LongOpenHashSet now, LongOpenHashSet above) {
		// (kept: what is wanted, and the tiles above it, which stand in until their place is there in finer tiles)
		// CHM entry iterators materialize a MapEntry even for every retained tile.
		// Its key iterator has the same traversal and removal semantics, including release order.
		for (Iterator<Long> it = HAVE.keySet().iterator(); it.hasNext(); ) {
			Long boxed = it.next();
			long key = boxed;
			if (now.contains(key) || above.contains(key) || drawn.contains(key)) continue;
			pruned++;
			REQUEST_HAVE.remove(key);
			ringSnapshot = null;
			CAME.remove(key);
			FIRST_LIVE.remove(boxed);
			// The old VBO still samples its colour slot until the tier swap.
			int tier = DhGroundTile.keyTier(key);
			LongOpenHashSet inLive = LIVE_KEYS[tier];
			if (inLive != null && inLive.contains(key)) RELEASE_LATER.add(boxed);
			else DhGroundMeshColours.release(key);
			DIRTY[tier] = true;
			it.remove();
		}
	}

	private static void rings(Vec3 cam, long now, boolean request) {
		int cells = BASE.cells(DhGroundConfig.meshCells());
		double height = Math.max(1, cam.y - level.getSeaLevel());
		int first = BASE.firstTier(0);
		while (first < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(first) * cells < 2 * height) first++;
		int highest = first;
		while (highest < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(highest) * cells < BASE.reach(DhGroundConfig.meshKm() * 1000)) highest++;
		boolean quota = DhGroundConfig.meshPutQuota();
		if (RINGS.ready()) {
			DhGroundRingPlanner.Plan plan;
			try {
				plan = RINGS.poll();
			} catch (java.util.concurrent.CompletionException failure) {
				if (failure.getCause() instanceof Error fatal) throw fatal;
				RadarAddonMod.LOGGER.warn("[DhGround] ring plan failed; retaining last complete cut", failure);
				return;
			}
			// A VS camera may bob across a tier boundary every tick. Accept a nearby
			// first cut before the next refresh instead of starving the initial view.
			boolean bootstrap = plan != null && ringPlan == null && Math.abs(plan.from()-first) <= 1
					&& Math.max(Math.abs(cam.x-plan.x()), Math.abs(cam.z-plan.z())) < 128;
			if (plan != null && (bootstrap || plan.from() == first && plan.top() == highest) && plan.cells() == cells && plan.quota() == quota
					&& Math.max(Math.abs(cam.x - plan.x()), Math.abs(cam.z - plan.z())) < 2048) {
				installRings(plan, now);
				// Never resubmit just because the initial cut was empty before this tick.
				if (!request || Math.max(Math.abs(cam.x - plan.x()), Math.abs(cam.z - plan.z())) < 128) return;
			}
		}
		double vx = 0, vz = 0;
		if (lastCam != null) {
			double dt = (now - lastAt) / 1e9, dx = cam.x - lastCam.x, dz = cam.z - lastCam.z;
			if (dt > 0 && Math.abs(dx) <= 4000 && Math.abs(dz) <= 4000) {
				vx = 0.5 * wayX + 0.5 * dx / dt;
				vz = 0.5 * wayZ + 0.5 * dz / dt;
			}
		}
		double scale = DhGroundFlightRadius.diveScale(vx, vz);
		vx *= scale;
		vz *= scale;
		// Numeric snapshot only. Publication and admission still validate live state.
		DhGroundRingPlanner.Plan previous = RING_REUSE ? ringPlan : null;
		boolean stable = previous != null && previous.x() == cam.x && previous.z() == cam.z
				&& previous.vx() == vx && previous.vz() == vz
				&& previous.from() == first && previous.top() == highest && previous.cells() == cells && previous.quota() == quota;
		if (quota && !stable && ringSnapshot == null) ringSnapshot = REQUEST_HAVE.clone();
		RINGS.submit(cam.x, cam.y, cam.z, vx, vz, now, first, highest, cells, quota, previous,
				quota && !stable ? ringSnapshot : null);
	}

	private static void installRings(DhGroundRingPlanner.Plan plan, long now) {
		LongOpenHashSet next = plan.wanted(), above = plan.split();
		boolean same = wanted == next;
		if (same) ringReuseHits++;
		if (!same || prunePending) {
			prunePending = true;
			pruneTiles(next, above);
			prunePending = false;
		}
		if (!same) {
			for (var it = ASKED.keySet().iterator(); it.hasNext();) {
				long k = it.nextLong();
				if (!next.contains(k) && !above.contains(k)) it.remove();
			}
			for (var it = EVER_ASKED.iterator(); it.hasNext();) {
				long k = it.nextLong();
				if (!next.contains(k) && !above.contains(k)) it.remove();
			}
		}
		if (lastCam != null && DhGroundUploadPacer.transition(from,plan.from(),Math.hypot(wayX,wayZ),
				Math.hypot(plan.vx(),plan.vz()))) landingUntil = now + DhGroundUploadPacer.TRANSITION_NS;
		from = plan.from(); top = plan.top(); ringCells = plan.cells();
		wayX = plan.vx(); wayZ = plan.vz(); lastAt = plan.sampled();
		lastCam = new Vec3(plan.x(),plan.y(),plan.z());
		order = plan.order();
		wanted = next;
		split = above;
		if (!same || ringPlan == null || ringPlan.quota() != plan.quota()) {
			colourDemand = new DhGroundColourDemand(next, above);
			TO_PUT.install(plan.horizon(), next, plan.quota());
		}
		ringPlan = plan;
		redrawSoon = true;
		near(lastCam);
		for (var it = ABSENT_LIVE.iterator(); it.hasNext();) {
			long key = it.nextLong();
			if (!REQUEST_HAVE.contains(key)) FIRST_LIVE.remove(key);
		}
		ABSENT_LIVE.clear();
	}

	private static long[] order = new long[0];
	/** The camera's way (blocks a second), from its place at each ring update; how far on the asks look (s). */
	private static double wayX, wayZ;
	private static final boolean NO_OUTER_CLOUDS=Boolean.getBoolean("radar.farmesh.opt.noOuterClouds");
	// A/B: isolate our optional DH database reader without disabling DH rendering or L0 terrain.
	private static final boolean ISOLATE_DH_L1=Boolean.getBoolean("radar.farmesh.opt.noDhL1Feed");
	private static final boolean LAND_PACER=!Boolean.getBoolean("radar.farmesh.opt.noLandingPacer");
	private static final DhGroundFrameBudget FRAME_BUDGET = new DhGroundFrameBudget();
	private static long laneDeadline;
	private static boolean askDue;
	private static final boolean FLUSH_RESERVE=!Boolean.getBoolean("radar.farmesh.opt.noFlushReserve");
	private static long flushEstimateNs;
	private static long landingUntil, recoveryUntil, pressuredFrames;
	private static int uploadLane;
	private static boolean uploadPressure, tracePaced;
	private static final boolean QUEUE_BUDGET = !Boolean.getBoolean("radar.farmesh.opt.noQueueBudget");
	private static int colourIntakeLeft, colourCleanupLeft, readyScanLeft;
	private static int traceBacklog;
	/** Trace-only snapshot: estimated speed and height, no absolute coordinates. */
	static void landingTrace(long[] rows,int offset) {
		rows[offset]=Math.round(Math.hypot(wayX,wayZ)*1000);
		rows[offset+1]=lastCam==null||level==null?Long.MIN_VALUE:Math.round((lastCam.y-level.getSeaLevel())*1000);
		rows[offset+2]=from; rows[offset+3]=top;
		rows[offset+4]=traceBacklog; rows[offset+5]=tracePaced?1:0;
		rows[offset+6]=lastPartDraws; rows[offset+7]=lastShaderApplies;
	}
	// Append-only CSV diagnostics: no per-frame allocations or GL readback.
	static final int FLIGHT_TRACE_WIDTH=9;
	// Instantaneous gauges. ASKED expires on the next admitted scan. Held totals count deferrals.
	static void queueTrace(long[] rows, int offset) {
		int dirty = 0;
		for (boolean d : DIRTY) if (d) dirty++;
		rows[offset] = ASKED.size();
		rows[offset + 1] = dirty;
		rows[offset + 2] = building();
		rows[offset + 3] = HAVE.size();
	}
	static void flightTrace(long[] rows,int offset) {
		rows[offset]=lowCruise?1:0;
		rows[offset+1]=cruisePressure?1:0;
		rows[offset+2]=colourPending();
		rows[offset+3]=READY.size();
		rows[offset+4]=DhGroundMeshTruth.backlog();
		rows[offset+5]=requestHeld;
		rows[offset+6]=buildHeld;
		rows[offset+7]=flushSlow;
		rows[offset+8]=fenceBusy;
	}
	private static Vec3 lastCam;
	private static long lastAt;

	/** Radius for the final pack colour transition only. DhGroundRings tests tile centres, so the
	 * last face can fall half a tile short. The camera can also move while the next plan is pending.
	 * Keep the nominal reach for requests, mesh projection, macro data and private depth. */
	static float radialReach(float nominal) {
		if (!(nominal > 0f) || !Float.isFinite(nominal) || ringPlan == null) return 0f;
		Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		double drift = Math.hypot(eye.x - ringPlan.x(), eye.z - ringPlan.z());
		if (!Double.isFinite(drift)) return 0f;
		return (float) Math.max(1.0, nominal - 0.5 * DhGroundTile.size(ringPlan.top()) - drift);
	}

	private static void ask(long now, long deadline) {
		if (!DhGroundMemoryGuard.baseRoom()) { requestHeld++; return; }
		// Expired timestamps no longer suppress retries. Prune in the original scan
		// so the same OWED limit also bounds storage when answers never arrive.
		for (var it = ASKED.values().iterator(); it.hasNext();) {
			if (now - it.nextLong() >= ASK_AGAIN) it.remove();
		}
		int owed = ASKED.size();
		int allowance = FLIGHT_GUARD && lowCruise ? DhGroundUploadPacer.requestLimit(cruisePressure, colourPending()+owed) : DhGroundAskPacket.MOST;
		allowance = DhGroundHorizon.requestBudget(allowance, colourPending() + owed, worldFrames,
			DhGroundFrameClock.lastWhole(), DhGroundFrameClock.wholeMedian(), DhGroundConfig.meshPutQuota(),
			wayX * wayX + wayZ * wayZ >= 55 * 55);
		if (DhGroundMemoryGuard.pressure() != 0 || DhGroundMemoryGuard.slow(now)) allowance = Math.min(allowance, 8);
		if (BASE.compact()) allowance = Math.min(allowance, BASE.requests(now,
			owed + colourPending(), DhGroundMemoryGuard.slow(now)));
		if (owed >= OWED || allowance == 0) { requestHeld++; return; }
		// (stand-ins first where nothing of any tier is had, then nearest first: DhGroundCover.askOrder)
		long[] ask = TO_PUT.askUntil(order, split, REQUEST_HAVE::contains, k -> {
			// (come, its colours being worked out: not asked again)
			if (!COLOURING.isEmpty() && COLOURING.containsKey(k)) return true;
			return ASKED.containsKey(k);
		}, top, Math.min(allowance, Math.min(DhGroundAskPacket.MOST, OWED - owed)), deadline - 40_000L);
		int n = ask.length;
		if (n == 0) return;
		if (System.nanoTime() >= deadline) { askDue = true; return; }
		for (long key : ask) {
			ASKED.put(key, now);
			EVER_ASKED.add(key);
		}
		if (BASE.compact()) BASE.sent(now, DhGroundMemoryGuard.slow(now));
		asked += n;
		if (worldAsked == 0) worldFirstAsk = now;
		worldAsked += n;
		DhGroundNetwork.CHANNEL.sendToServer(lastCam == null ? new DhGroundAskPacket(ask, true)
			: new DhGroundAskPacket(ask, true, lastCam.x, lastCam.y, lastCam.z, wayX, wayZ));
	}

	/**
	 * Stutter 11-24: a tile's colours were worked out here, on the client thread (a coarse tile 6-7 ms, up to 19; up to 200 tiles
	 * a second). Now on COLOUR_THREADS of their own (COLOURING: come, being worked out, not asked again); the render thread only
	 * puts the finished texels into the texture and uploads them, within the frame's upload budget (colourOne()).
	 */
	private static final java.util.concurrent.ConcurrentHashMap<Long, Long> COLOURING = new java.util.concurrent.ConcurrentHashMap<>();
	/** Jobs that failed (an exception or an error), colours and tier builds; a failed tile is asked again, a failed tier built again. */
	private static long colourFailed, buildFailed;
	/** When each tier's build now being made was handed to the filling thread (ns; 0: none). */
	private static final long[] BUILD_SINCE = new long[DhGroundTile.TIERS];
	/** From the colour threads: {tile, texels, generation, ns, token, rank, order, original packet, borrowed truth}. */
	private static final DhGroundCountedQueue<Object[]> COLOURED = new DhGroundCountedQueue<>();
	private static java.util.concurrent.ExecutorService colourer;
	private static final int COLOUR_THREADS = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 8));
	private static long coloured, colourNanos, colourMost, commits, commitNanos, commitMost;
	/** A tier's two textures made this frame already (each some MB; at most one tier's a frame). */
	private static boolean texturesMade;
	/** WATER-0 diagnostics (/radar_farmesh waterdiag; 0 off, not kept). */
	static volatile int waterDiag;

	/** The server's answer (client thread): its colours handed to the colour threads. */
	static void accept(DhGroundTile[] tiles) {
		long a0 = DhGroundFrameClock.start();
		try {
			accept0(tiles);
		} finally {
			DhGroundFrameClock.end(DhGroundFrameClock.ACCEPT, a0);
		}
	}

	private static void accept0(DhGroundTile[] tiles) {
		if (groundless && tiles.length > 0) {
			groundless = false;
			RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH resumed after the first terrain answer");
		}
		for (DhGroundTile t : tiles) {
			answered++;
			worldAnswered++;
			long key = t.key();
			ASKED.remove(key);
			if (!wanted.contains(key) && !split.contains(key)) {
				// (came after it stopped being wanted: dropped; counted for /radar_farmesh holes)
				lateDropped++;
				continue;
			}
			queueColour(t);
		}
	}

	/** A new packet or a result superseded by stronger truth. Pixel work always stays on the colour pool. */
	private static void queueColour(DhGroundTile incoming) {
		if (level == null) return;
		long key = incoming.key();
		// Each entry owns its token: finishing an old generation must never remove a newer queued result.
		long since = System.nanoTime();
		if (COLOURING.putIfAbsent(key, since) != null) { duplicateAnswers++; return; }
		Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		int g = generation;
		colourPool().execute(() -> {
			long c0 = System.nanoTime(), al = DhGroundFrameClock.threadAllocated();
			int[] px = null;
			DhGroundTile t = incoming;
			DhGroundTile borrowed = null;
			// Every admitted job returns a result, including failure, so it cannot leave a permanent queued hole.
			try {
				if(CANCEL_COLOUR && (g!=generation || !colourDemand.needs(key) || !java.util.Objects.equals(COLOURING.get(key),since))) px=CANCELLED_COLOUR;
				else {
					borrowed = HAVE.get(key);
					t = DhGroundTruthApply.retain(incoming, borrowed);
					px = DhGroundMeshColours.pixels(t, biomes, LOOKS);
				}
			} catch (Throwable ex) {
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: a tile's colours could not be worked out", ex);
			} finally {
				DhGroundFrameClock.workerAllocated(al);
				if(g==generation) {
					COLOURED.add(new Object[] {t,px,g,System.nanoTime()-c0,since,null,null,incoming,borrowed});
					if(px!=CANCELLED_COLOUR) COLOURED_IN.incrementAndGet();
				}
			}
		});
	}

	/**
	 * One tile's worked-out colours into its tier's texture, then had (the old accept()'s order: its colours first, so a tier
	 * filled in between never finds it without its block). False: nothing to do now.
	 */
	/** When colourOne last ran (the only way tiles count as come); the client tick logs a stall (server session 11-25). */
	private static long colourCallAt = System.nanoTime(), stallSaidAt;

	// One owner for request and publication order. Both share the existing per-frame budget.
	private static final DhGroundHorizon TO_PUT = new DhGroundHorizon();
	private static long putOrder;

	private static boolean colourOne() {
		colourCallAt = System.nanoTime();
		// Bound queue intake during a pressured frame; remaining entries stay queued.
		while (colourIntakeLeft > 0 && System.nanoTime() < laneDeadline) {
			Object[] in=COLOURED.poll();
			if(in==null) break;
			colourIntakeLeft--;
			DhGroundTile tile=(DhGroundTile)in[0];
			if(CANCEL_COLOUR && (in[1]==CANCELLED_COLOUR || (Integer)in[2]!=generation || !colourDemand.needs(tile.key()) || !java.util.Objects.equals(COLOURING.get(tile.key()),in[4]))) {
				COLOURING.remove(tile.key(),(Long)in[4]); cancelledColours++; continue;
			}
			Object[] e=in; // producer reserves ranking fields
			e[6] = putOrder++;
			TO_PUT.add(e, wanted, DhGroundConfig.meshPutQuota());
		}
		Object[] r;
		while (colourCleanupLeft > 0 && System.nanoTime() < laneDeadline && (r = TO_PUT.peek()) != null) {
			colourCleanupLeft--;
			DhGroundTile t = (DhGroundTile) r[0];
			if ((Integer) r[2] != generation) {
				// (another generation's: its entry, if it is still there, cleared; a new one for the same tile is not)
				TO_PUT.poll();
				COLOURING.remove(t.key(), (Long) r[4]);
				continue;
			}
			if(CANCEL_COLOUR && (!colourDemand.needs(t.key()) || !java.util.Objects.equals(COLOURING.get(t.key()),r[4]))) {
				TO_PUT.poll(); COLOURING.remove(t.key(),(Long)r[4]); cancelledColours++; continue;
			}
			long key = t.key();
			int[] px = (int[]) r[1];
			if (px == null || (!wanted.contains(key) && !split.contains(key))) {
				TO_PUT.poll();
				COLOURING.remove(key, (Long) r[4]);
				if (px == null) colourFailed++;
				else lateDropped++;
				continue;
			}
			DhGroundTile borrowed = (DhGroundTile) r[8], current = HAVE.get(key);
			if (borrowed != current && !DhGroundMeshTruthLay.same(borrowed, current)) {
				// Truth changed while colours ran. Only rebase the original packet;
				// borrowed L0 must not masquerade as a new observation.
				TO_PUT.poll();
				COLOURING.remove(key, (Long) r[4]);
				queueColour((DhGroundTile) r[7]);
				continue;
			}
			// Do not allocate a pair for failed, stale or out-of-view jobs. Leave
			// both queue position and token intact while preparing a cold tier.
			if (System.nanoTime() >= laneDeadline) return false;
			if (!DhGroundMeshColours.ready(t.tier)) {
				if (texturesMade) return false;
				texturesMade = true;
				if (!DhGroundMeshColours.prepareOne(t.tier)) return false;
				if (System.nanoTime() >= laneDeadline) return false;
			}
			TO_PUT.poll();
			COLOURING.remove(key, (Long) r[4]);
			long s0 = System.nanoTime();
			RELEASE_LATER.remove(key);
			DhGroundMeshColours.put(t, px, low() && t.tier <= from + 2, HAVE::containsKey);
			// (meshBatchUpload off: put() sent it at once; its bytes counted here, flush() at the frame's end has none left)
			if (!DhGroundConfig.meshBatchUpload()) DhGroundFrameClock.uploaded(DhGroundMeshColours.lastFlushBytes);
			putThisFrame++;
			HAVE.put(key, t);
			if (REQUEST_HAVE.add(key)) ringSnapshot = null;
			CAME.put(key, System.nanoTime());
			DIRTY[t.tier] = true;
			// (the next finer tier's edge meets this one's tiles: DhGroundMeshBand)
			if (t.tier > 0) DIRTY[t.tier - 1] = true;
			redrawSoon = true;
			long took = System.nanoTime() - s0;
			coloured++;
			colourNanos += (Long) r[3];
			colourMost = Math.max(colourMost, (Long) r[3]);
			commits++;
			commitNanos += took;
			commitMost = Math.max(commitMost, took);
			return true;
		}
		return false;
	}

	/**
	 * Evidence for holes (Fable 11-23): the wanted tiles whose place is not on screen (no live drawn tile on it, above or below),
	 * each with its state and its tiles above: W wanted, S split, A asked ever, H had, D drawn, L live. Logged every 2 s while
	 * there are any (meshHoleLog) and by /radar_farmesh holes.
	 */
	/** For the self-check (DhGroundSelfCheck): holes at the last look, coarser-than-wanted now, wanted / come / live. */
	static int lastHoles;

	static double coarserNow() {
		return nearNow;
	}

	static int[] counts() {
		return new int[] {wanted.size(), wantedCome(), wantedLive()};
	}

	static String holes(Vec3 cam, boolean always) {
		Set<Long> above = new HashSet<>();
		for (long k : drawn) for (long p = DhGroundTile.parent(k); p != DhGroundTile.NONE_KEY && above.add(p); p = DhGroundTile.parent(p)) {
		}
		// Diagnostics need only the nearest five holes, even on a cold ring.
		long[] distance = new long[5], nearest = new long[5];
		int bare = 0;
		for (long k : wanted) {
			if (drawn.contains(k) && live(k)) continue;
			if (com.yourname.radaraddon.dhground.DhGroundCover.replaced(k, drawn, above, DhGroundMesh::live)) continue;
			double d = Math.max(Math.abs(DhGroundTile.centre(DhGroundTile.keyTier(k), DhGroundTile.keyX(k)) - cam.x), Math.abs(DhGroundTile.centre(DhGroundTile.keyTier(k), DhGroundTile.keyZ(k)) - cam.z));
			int at = Math.min(bare++, 5);
			while (at > 0 && distance[at - 1] > (long) d) {
				if (at < 5) { distance[at] = distance[at - 1]; nearest[at] = nearest[at - 1]; }
				at--;
			}
			if (at < 5) { distance[at] = (long) d; nearest[at] = k; }
		}
		lastHoles = bare;
		if (bare == 0 && !always) return "";
		StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "[DhGround] FAR-MESH holes: %d wanted tiles not on screen (of %d); late answers dropped %d, tiles let go %d; nearest:", bare, wanted.size(), lateDropped, pruned));
		for (int q = 0; q < Math.min(5, bare); q++) {
			long k = nearest[q];
			b.append(String.format(Locale.ROOT, " | %d m t%d(%d,%d)", distance[q], DhGroundTile.keyTier(k), DhGroundTile.keyX(k), DhGroundTile.keyZ(k)));
			for (long p = k; p != DhGroundTile.NONE_KEY && DhGroundTile.keyTier(p) <= top; p = DhGroundTile.parent(p)) {
				b.append(' ').append(DhGroundTile.keyTier(p)).append(':')
					.append(wanted.contains(p) ? "W" : "").append(split.contains(p) ? "S" : "").append(EVER_ASKED.contains(p) ? "A" : "").append(ASKED.containsKey(p) ? "a" : "")
					.append(HAVE.containsKey(p) ? "H" : "").append(drawn.contains(p) ? "D" : "").append(live(p) ? "L" : "");
			}
		}
		String out = b.toString();
		RadarAddonMod.LOGGER.info(out);
		return out;
	}

	private static volatile Object[] coverDone;
	private static boolean coverBusy;
	private static java.util.concurrent.ExecutorService coverer;
	private static long coverWorkNanos, coverWorkMost;

	/** Wanted tiles come (data here) / on screen (in a live buffer): Fable 11-23, "all in" counts by what is on screen. */
	private static int wantedCome() {
		int n = 0;
		for (long k : wanted) if (HAVE.containsKey(k)) n++;
		return n;
	}

	private static int wantedLive() {
		int n = 0;
		for (long k : wanted) if (live(k)) n++;
		return n;
	}

	/** Is tile k in its tier's buffer on the GPU now? */
	private static boolean live(long k) {
		LongOpenHashSet in = LIVE_KEYS[DhGroundTile.keyTier(k)];
		return in != null && in.contains(k);
	}

	private static void changed(int tier) {
		DIRTY[tier] = true;
		if (tier > 0) DIRTY[tier - 1] = true;
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent e) {
		// (stutter 11-24: each frame's own cost, from one AFTER_SKY to the next, for status and the self-check; DhGroundFrameClock)
		RenderLevelStageEvent.Stage st = e.getStage();
		if (st == RenderLevelStageEvent.Stage.AFTER_SKY) DhGroundFrameClock.frame();
		else DhGroundFrameTrace.stage(st);
		long t0 = DhGroundFrameClock.start();
		try {
			render(e);
		} finally {
			DhGroundFrameClock.end(DhGroundFrameClock.RENDER, t0);
			DhGroundSelfCheck.renderTime(System.nanoTime() - t0, st == RenderLevelStageEvent.Stage.AFTER_SKY);
		}
	}

	private static void render(RenderLevelStageEvent e) {
		// Independent volumetric clouds still consume this frame's DH/vanilla depth in native/off mode.
		if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			FarFxDepth.beginFrame();
			DhGroundStays.prepare(e);
		}
		if (!DhGroundConfig.legacyTerrain()) return;
		if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			frames++;
			cloudWaterFrame = false;
			compFrame = false;
			dhFrame = false;
			dhReady = false;
			DhGroundComposite.frameStart();
			com.yourname.radaraddon.dhground.DhGroundMeshMath.curved = DhGroundConfig.meshCornerCurve();
		}
		// Never draw or upload old-layout geometry between a config change and the next tick's reset.
		if (on() && level != null && !atlasModeMatches()) {
			compFrame = dhFrame = dhReady = false;
			return;
		}
		// (②B: with a shader pack and meshWithShaders = after, the scene's depth is kept at AFTER_WEATHER and the mesh drawn at
		// AFTER_LEVEL, after the pack's composite, into the sky's pixels; DhGroundMeshAfterPack)
		boolean afterPack = DhGroundConfig.mesh() && DhGroundConfig.meshWithShaders() && shaderPack();
		if (afterPack) {
			RenderLevelStageEvent.Stage st = e.getStage();
			if (st != RenderLevelStageEvent.Stage.AFTER_WEATHER && st != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
			if (DhGroundMeshAfterPack.shadowPass()) {
				DhGroundMeshAfterPack.shadowSkips++;
				return;
			}
			if (level == null || Minecraft.getInstance().level != level || !groundWorld(level)) return;
			if (st == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
				DhGroundMeshAfterPack.keepDepth();
				DhGroundMeshAfterPack.keepView(e.getPoseStack().last().pose(), e.getProjectionMatrix());
				return;
			}
		}
		else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
			dhPass(e);
			return;
		}
		// (unified composite: the ground pass after vanilla's cutout layer, the water pass after its translucent one; DhGroundComposite)
		else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
			compositePass(e, false);
			return;
		}
		else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
			compositePass(e, true);
			return;
		}
		else if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
		if (!on()) {
			// (the boxes: the fog disk alone, against the dark below the horizon past what Distant Horizons draws; user 11-23)
			ClientLevel l = Minecraft.getInstance().level;
			ShaderInstance sh = DhGroundMeshShader.get();
			if (l == null || sh == null || !DhGroundConfig.client() || !DhGroundConfig.horizonDisk() || !net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons") || shaderPack() || !groundWorld(l)) return;
			Vec3 c = e.getCamera().getPosition();
			if (c.y <= l.getSeaLevel() + 1) return;
			float[] fog = RenderSystem.getShaderFogColor();
			sh.safeGetUniform("FarFogColor").set(fog[0], fog[1], fog[2], 1f);
			float view = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16f;
			sh.safeGetUniform("FarFog").set(view, view * 4);
			sh.safeGetUniform("FarHighAir").set(0f);
			sh.safeGetUniform("FarSkyParams").set(0f,0f,0f);
			sh.safeGetUniform("FarCurve").set(0f);
			sh.safeGetUniform("FarCurveFrom").set(0f);
			sh.safeGetUniform("FarMode").set(0f);
			sh.safeGetUniform("FarArt").set(0f);
			sh.safeGetUniform("FarSurface").set(0f, 0f, 0f, 0f);
			sh.safeGetUniform("FarPolish").set(0f, 0f, 0f, 0f);
			DhGroundMeshShader.valley(sh, false);
			sh.safeGetUniform("FarAtmosphere").set(0f, 0f);
			sh.safeGetUniform("FarOrigin").set(0f, 0f, 0f);
			boolean wasDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), wasMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
			int wasTex0 = RenderSystem.getShaderTexture(0), wasTex1 = RenderSystem.getShaderTexture(1);
			try {
				RenderSystem.disableDepthTest();
				RenderSystem.depthMask(false);
				RenderSystem.disableCull();
				drawDisk(e, c, sh, l);
			} finally {
				VertexBuffer.unbind();
				RenderSystem.setShaderTexture(0, wasTex0);
				RenderSystem.setShaderTexture(1, wasTex1);
				if (wasCull) RenderSystem.enableCull(); else RenderSystem.disableCull();
				if (wasDepthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
				RenderSystem.depthMask(wasMask);
			}
			return;
		}
		// (only where there is open ground under a sky: not the Nether (a roof), not the End (islands in the void); selfcheck 11-24:
		// the End drew rings of made-up ground, the Nether the fog disk as a blue band)
		if (level == null || Minecraft.getInstance().level != level || !groundWorld(level)) return;
		ShaderInstance shader = DhGroundMeshShader.get();
		if (shader == null) {
			if (!saidShader) {
				saidShader = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: its shader did not load; nothing drawn");
			}
			return;
		}
		Vec3 cam = e.getCamera().getPosition();
		// One policy snapshot for this draw and its later G/W passes. A flight
		// update cannot turn the nominal-radius mask back on between the passes.
		latchNearBackfill();
		arrive(cam);
		if (ringPlan == null) {
			// Only sky while waiting for terrain. Never invent a one-cell fog disk.
			if (afterPack) {
				PACK_CHANNELS.save();
				try { DhGroundMeshAfterPack.skyOnly(); }
				finally { PACK_CHANNELS.restore(); }
			}
			return;
		}
		// (AIRC review 11-23: the state as it was found is put back afterwards)
		boolean wasDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), wasBlend = GL11.glIsEnabled(GL11.GL_BLEND), wasMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		// (texture unit 1 is the game's overlay texture: put back; Sampler1 is the water's colour here)
		int wasTex0 = RenderSystem.getShaderTexture(0), wasTex1 = RenderSystem.getShaderTexture(1);
		// fog by the camera's height (7e-3): from twice the height on (at least a third of the way), all fog at the outermost ring's edge
		double reach = (double) DhGroundTile.cell(top) * Math.max(1, ringCells), height = Math.max(0, cam.y - level.getSeaLevel());
		float fogEnd = (float) (reach * 0.97), fogStart = (float) Math.min(0.9 * fogEnd, Math.max(0.35 * fogEnd, 2 * height));
		float[] fog = RenderSystem.getShaderFogColor();
		shader.safeGetUniform("FarFogColor").set(fog[0], fog[1], fog[2], 1f);
		shader.safeGetUniform("FarFog").set(fogStart, fogEnd);
		shader.safeGetUniform("FarDebug").set(DhGroundMeshBuild.debug == 3 ? 1f : 0f);
		shader.safeGetUniform("FarMode").set(0f);
		// (meshArt, Fable 11-24 round 1: aerial perspective L 14 km up to 500 over the sea, 60 km at 8000 and on; the haze the
		// horizon's sky 15 % toward white, a little bluer; desaturation (1 - T)^0.7)
		boolean art = DhGroundConfig.meshArt() && !afterPack;
		boolean surface = art && atlasUpgraded;
		boolean polish = surface && DhGroundConfig.meshPolish();
		boolean atmosphere = polish && DhGroundConfig.meshAtmosphere();
		DhGroundMeshShader.valley(shader, atmosphere);
		float solarY = (float) Math.cos(2 * Math.PI * level.getTimeOfDay(e.getPartialTick()));
		// No visual tone mapping for third-party packs. Positions repeat exactly at 64 km, independently of cloud drift.
		shader.safeGetUniform("FarSurface").set(surface ? 1f : 0f, (float) (cam.x % 65536), (float) (cam.z % 65536), solarY);
		DhGroundProxies.light(level, shader, solarY);
		double hazeH = Math.max(0, cam.y - level.getSeaLevel());
		// (round 6, Fable A: thicker, sooner: 9.5 km low, the same ratio up as before, 18 km at 8000)
		// (the far clouds still take a length by the height; the ground's haze is by height in the shader, r10)
		float hazeL = (float) (9500 + (18000 - 9500) * Math.max(0, Math.min(1, (hazeH - 2000) / 6000)));
		float highAir = level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? DhGroundHighAir.weight(hazeH) : 0f;
		float highSky = level.dimension() == net.minecraft.world.level.Level.OVERWORLD && DhGroundConfig.meshSky() ? DhGroundHighAir.skyWeight(hazeH) : 0f;
		if (!afterPack && highSky > 0f && (DhGroundMeshShader.highSky() == null || !DhGroundMeshSky.validProjection(e.getPoseStack().last().pose(), e.getProjectionMatrix()))) highSky = 0f;
		shader.safeGetUniform("FarHighAir").set(highAir);
		hazeL += (Math.max(hazeL, 45000f + 2f * (float) hazeH) - hazeL) * highAir;
		// (user 11-24, rain at 706: the horizon white under a grey sky. The haze's whiteness, its blue and the band's whiteness
		// go with the weather: in full rain or thunder none, the haze and the band the vanilla fog's own colour, never brighter
		// than the sky's bottom)
		float dry = 1 - Math.max(level.getRainLevel(e.getPartialTick()), level.getThunderLevel(e.getPartialTick()));
		// (user 11-24, night at 706: still a white band over a black sky: "toward white" lifts a near black fog to grey. Now by the
		// fog's own colour, multiplied: the haze 6% brighter (a little bluer), the band BAND_LIFT; both never over
		// DhGroundMeshSky.CAP times the vanilla horizon's luminance; and by the weather as before)
		HAZE[0] = fog[0];
		HAZE[1] = fog[1];
		HAZE[2] = fog[2] * (1 + 0.04f * dry);
		for (int i = 0; i < 3; i++) BAND[i] = fog[i] * (1 + (BAND_LIFT - 1) * dry);
		float fogLum = 0.2126f * fog[0] + 0.7152f * fog[1] + 0.0722f * fog[2];
		float[] hz = DhGroundMeshSky.capped(new float[] {HAZE[0], HAZE[1], HAZE[2], 1}, fogLum), bd = DhGroundMeshSky.capped(new float[] {BAND[0], BAND[1], BAND[2], 1}, fogLum);
		// (V8, user 11-24 on the freeze's sunset, "done very well": at sunrise and sunset, by the vanilla sky's own glow there
		// (DimensionSpecialEffects.getSunriseColor's strength) and the weather, the freeze 777191339's band and haze as they were:
		// the fog's colour 75% / 12% toward white, the haze's blue a little up; the cap and no lift only at noon, night and rain)
		// (sunset2 / pixdiff 11-25: vanilla's glow is some 0.9 at the sun's setting (12500: 0.906), the freeze's look restored only
		// that far: the band 8% short of the approved freeze facing west, a quarter of its pixels over 2% darker. Full from 0.5 up,
		// smoothly from none)
		float glow = (float) DhGroundMeshSky.smooth(0, 0.5, sunsetGlow(e.getPartialTick())) * dry * (1f - 0.82f * highSky);
		// Match DH's lightmap. The sunset band no longer restores full noon illumination.
		if (surface) glow *= 0.12f;
		for (int i = 0; i < 3; i++) {
			float freezeHaze = Math.min(1f, (fog[i] + (1 - fog[i]) * 0.12f) * (i == 2 ? 1.05f : 1f)), freezeBand = Math.min(1f, fog[i] + (1 - fog[i]) * 0.75f);
			HAZE[i] = Math.min(1f, hz[i]) + (freezeHaze - Math.min(1f, hz[i])) * glow;
			BAND_BASE[i] = Math.min(1f, bd[i]);
			BAND[i] = BAND_BASE[i] + (freezeBand - BAND_BASE[i]) * glow;
		}
		SUNSET_GLOW = glow;
		shader.safeGetUniform("FarGlow").set(glow);
		// (user 11-24, night at 578; AIRC: land lit as the water is, by the light map's sky texel (FarWaterLight); meshArtLight has its own)
		shader.safeGetUniform("FarLandLit").set(DhGroundConfig.meshArtLight() ? 0f : 1f);
		shader.safeGetUniform("FarAo").set(DhGroundConfig.meshArtAo() ? 1f : 0f);
		shader.safeGetUniform("FarOptics").set(DhGroundConfig.meshWaterOptics() ? 1f : 0f);
		// (the loaded square about the camera's chunk, for the sunset light's way in past its edge (edgeW))
		int rdNow = DhGroundFlightRadius.effective();
		// Refresh before either radius fallback reads available(). The first draw after
		// a world change must leave real gaps to the mesh. G/W reuse this frame's sample.
		DhGroundNearCoverage.sample(cam);
		double scx = (Math.floor(cam.x / 16) + 0.5) * 16, scz = (Math.floor(cam.z / 16) + 0.5) * 16;
		shader.safeGetUniform("FarVanillaSquare").set(rdNow == 0 ? 0f : (rdNow + 0.5f) * 16f, (float) (scx - cam.x), (float) (scz - cam.z), useNearRadiusExclusion(DhGroundConfig.meshYieldLoaded()) ? 1f : 0f);
		// (the stutter / water session's water (6b049d1ab): the vanilla sky's own colour now, and the sun or moon always)
		Vec3 skyTop = level.getSkyColor(cam, e.getPartialTick());
		shader.safeGetUniform("FarSkyTop").set((float) skyTop.x, (float) skyTop.y, (float) skyTop.z);
		shader.safeGetUniform("FarArt").set(art ? 1f : 0f);
		if (art && DhGroundConfig.meshArtLight()) artLight(shader, e, fog, dry);
		else {
			sunNow(shader, e, dry);
			shader.safeGetUniform("FarLight").set(0f, 0f, 0f, 0f);
		}
		// (round 4: the desaturation sooner from high up: at 2000 m the half way was twice as saturated as near, r2)
		// (r10: the haze by height, analytic in the shader: 6.5 km long at the sea, its density down by e every 1350 blocks up)
		shader.safeGetUniform("FarPolish").set(polish ? 1f : 0f, (float) level.getSeaLevel(), 1f - dry, solarY);
		// Volume clouds own the nearby shadow map. Only fill the distance where it fades.
		boolean cloudShade = art && DhGroundConfig.cloudsEnabled() && DhGroundConfig.meshArtCloudShadows();
		boolean volumeShade = atmosphere && cloudShade && com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()
				&& com.yourname.radaraddon.weather.WeatherConfig.cloudGroundShadows();
		shader.safeGetUniform("FarAtmosphere").set(atmosphere ? 1f : 0f,
				!atmosphere || !cloudShade ? 0f : volumeShade ? 2f : 1f);
		shader.safeGetUniform("FarHazeH").set((float) hazeH, polish ? 1550f - 170f * dry : 1350f);
		float altitudeMix = (float) Math.max(0, Math.min(1, (hazeH - 500) / 1500));
		if (polish) shader.safeGetUniform("FarHaze").set(5300f + 1850f * dry, 1.53f + 0.23f * dry - 0.42f * altitudeMix);
		else shader.safeGetUniform("FarHaze").set(surface ? 6350f + 1050f * dry : 6500f,
				surface ? 1.90f - 0.55f * altitudeMix : 1.5f - 0.9f * altitudeMix);
		shader.safeGetUniform("FarHazeColor").set(HAZE[0], HAZE[1], HAZE[2]);
		// (cloud shadows, Fable E: 6 blocks a second east, 3.6 south; the place wrapped at the pattern's period, 64 x 3000 blocks;
		// 6.5% at most with polish. Disabled with volumetric clouds and in full rain.)
		double drift = (level.getGameTime() + e.getPartialTick()) / 20.0, period = 64 * 3000.0;
		float shadow = cloudShade && !com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active() ? (polish ? 0.065f : surface ? 0.105f : 0.18f) * (1 - level.getRainLevel(e.getPartialTick())) : 0f;
		double driftX = cam.x + 6 * drift, driftZ = cam.z + 3.6 * drift;
		CLOUD_X = (float) ((driftX % period + period) % period);
		CLOUD_Z = (float) ((driftZ % period + period) % period);
		double macroPeriod = 16 * period;
		CLOUD_MACRO_X = (float) ((driftX % macroPeriod + macroPeriod) % macroPeriod) - CLOUD_X;
		CLOUD_MACRO_Z = (float) ((driftZ % macroPeriod + macroPeriod) % macroPeriod) - CLOUD_Z;
		shader.safeGetUniform("FarCloud").set(CLOUD_X, CLOUD_Z, dry, shadow);
		// (far clouds 11-25: each shadow under its cloud along the sun (vanilla's sun crosses east-west: world x only); faded
		// out with the sun low (the offset grows without bound) and at night)
		{
			double th = 2 * Math.PI * level.getTimeOfDay(e.getPartialTick());
			double sx = -Math.sin(th), sy = Math.cos(th);
			float w = (float) DhGroundMeshSky.smooth(0.12, 0.35, sy);
			// (meshClouds off: w -1, the shadows as the freeze has them (AIRC review 11-25))
			if (!(DhGroundConfig.meshClouds() && !com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active())) shader.safeGetUniform("FarCloudSun").set(0f, 0f, 0f, -1f);
			else shader.safeGetUniform("FarCloudSun").set(sy > 0.05 ? (float) (sx / sy) : 0f, 0f, (float) (DhGroundConfig.meshCloudY() - level.getSeaLevel()), w);
		}
		// (PL-025 §8 ⑨: the made-up planet's curve, none low down, all from 5000 over the sea)
		double overSea = cam.y - level.getSeaLevel(), bend = DhGroundConfig.meshCurvature() ? DhGroundMeshSky.smooth(500, 5000, overSea) : 0, planet = DhGroundHighAir.visualRadius(DhGroundConfig.meshPlanetKm() * 1000.0, overSea);
		drawCurve = (float) (bend / (2 * planet));
		shader.safeGetUniform("FarCurve").set(drawCurve);
		// (unified composite, AIRC 11-25 (1): decided here, before anything is drawn. Within what vanilla and DH draw the mesh is
		// compared with their geometry, which does not bend: on composite frames the curve starts only past that reach (curveFrom),
		// the horizon's dip worked out for that shape (dipFor; with no offset exactly the old value). Legacy frames as before)
		boolean compNow = !afterPack && DhGroundComposite.decide(true, true) == DhGroundComposite.NONE;
		boolean packPrime = afterPack && DhGroundConfig.meshComposite() && DhGroundComposite.packPrime && DhGroundComposite.primeReady();
		double curveFrom = (compNow || packPrime) && bend > 0 ? curveFrom(e.getPartialTick()) : 0;
		drawCurveFrom = (float) curveFrom;
		shader.safeGetUniform("FarCurveFrom").set(drawCurveFrom);
		DhGroundStays.environment(HAZE, drawCurve, drawCurveFrom);
		DhGroundMeshClouds.curveFrom = curveFrom;
		double dipNow = dipFor(overSea, bend, planet, curveFrom);
		if (highSky > 0f && bend > 0 && overSea > 0) {
			double rEff = planet / bend;
			dipNow += (DhGroundHighAir.tangentDip(overSea,rEff,curveFrom)-dipNow)*highSky;
		}
		float skyMatch = !afterPack && DhGroundMeshShader.highSky() != null ? highSky : 0f;
		shader.safeGetUniform("FarSkyParams").set((float)dipNow,skyMatch,dry);
		double airSunAngle = 2*Math.PI*level.getTimeOfDay(e.getPartialTick());
		var airPackSun=afterPack?DhGroundPackSun.direction(level):null;
		shader.safeGetUniform("FarAirSun").set(airPackSun==null?(float)-Math.sin(airSunAngle):airPackSun.x,
		    airPackSun==null?(float)Math.cos(airSunAngle):airPackSun.y,airPackSun==null?0f:airPackSun.z);
		float outerCloudReach = art && (DhGroundConfig.meshClouds() && !com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()) && skyMatch > 0f && bend > 0 ? (float)reach : 0f;
		if (NO_OUTER_CLOUDS) outerCloudReach = 0f;
		Vec3 cloudLight = level.getCloudColor(e.getPartialTick());
		float aboveCloud = (float)Math.max(0,cam.y-DhGroundConfig.meshCloudY());
		DhGroundMeshSky.outerClouds(shader,CLOUD_X,CLOUD_Z,aboveCloud,outerCloudReach,cloudLight);
		boolean macroActive=DhGroundConfig.meshTruthHeights() && DhGroundL1Feed.macroNow()
			&& net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons") && !afterPack && skyMatch>0f && bend>0 && overSea>8000;
		var macroSnapshot=macroActive?DhGroundMacroLod.snapshot():null;
		float geoOn=level.dimension()==net.minecraft.world.level.Level.OVERWORLD && !Boolean.getBoolean("radar.farmesh.opt.noProceduralPlanet")
		    && Double.isFinite(cam.x) && Double.isFinite(cam.z)?1f:0f;
		shader.safeGetUniform("PlanetGeo").set((float)(cam.x*0.000001),(float)(cam.z*0.000001),geoOn);
		DhGroundMacroLod.bind(shader,macroSnapshot,cam.x,cam.z,reach,level.getSeaLevel(),macroActive);
		if (!afterPack && skyMatch > 0f && DhGroundMeshShader.highSky() != null) {
			DhGroundMeshSky.outerClouds(DhGroundMeshShader.highSky(),CLOUD_X,CLOUD_Z,aboveCloud,outerCloudReach,cloudLight);
			DhGroundMeshShader.highSky().safeGetUniform("PlanetGeo").set((float)(cam.x*0.000001),(float)(cam.z*0.000001),geoOn);
			DhGroundMacroLod.bind(DhGroundMeshShader.highSky(),macroSnapshot,cam.x,cam.z,reach,level.getSeaLevel(),macroActive);
		}
		int wasTex2 = RenderSystem.getShaderTexture(2);
		if (afterPack) PACK_CHANNELS.save();
		try {
		RenderSystem.disableCull();
		RenderSystem.disableBlend();
		// first a disk at sea level far past the rings, all fog: high up, below the horizon past the rings the vanilla sky's dark
		// lower half showed (a dark band, a black frame); depth neither tested nor written
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		shader.safeGetUniform("FarOrigin").set(0f, 0f, 0f);
		// (with a shader pack the sky is the pack's: no disk, no zenith or band of air; the mesh into our frame buffer)
		if (afterPack && !DhGroundMeshAfterPack.begin()) return;
		Matrix4f camView = afterPack ? DhGroundMeshAfterPack.view() : e.getPoseStack().last().pose(), camProj = afterPack ? DhGroundMeshAfterPack.projection() : e.getProjectionMatrix();
		// (SP-B: lit like the pack: the sun, the sky's colour from the picture; FarMode 1)
		if (afterPack && !DhGroundMeshAfterPack.light(shader, camView, camProj, dipNow, level, e.getPartialTick(), fog)) return;
		if (!afterPack && cam.y > level.getSeaLevel() + 1 && DhGroundConfig.horizonDisk() && (highSky < 1f || DhGroundMeshShader.highSky() == null)) drawDisk(e, cam, shader, level);
		// (⑨: the zenith and the band of air, over the vanilla sky and the disk's edge, under the ground of ours)
		if (!afterPack && art && DhGroundConfig.meshArtSky() && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) DhGroundMeshSky.tint(e.getPoseStack().last().pose(), e.getProjectionMatrix(), dipNow, fog, dry * (1f - highSky));
		if (!afterPack && DhGroundConfig.meshSky() && overSea > 0) DhGroundMeshSky.draw(e.getPoseStack().last().pose(), e.getProjectionMatrix(), overSea, dipNow, art ? HAZE : null, fog, highSky,
			2 * Math.PI * level.getTimeOfDay(e.getPartialTick()), dry, bend / (2 * planet), curveFrom);
		float far = (float) DhGroundHighAir.meshFarPlane(reach,height,bend/(2*planet),curveFrom,highAir,Math.sqrt(2.0)*DhGroundTile.size(top));
		float near = (float) DhGroundHighAir.meshNearPlane(height,highAir,far);
		Matrix4f proj = new Matrix4f(camProj);
		proj.m22((far + near) / (near - far));
		proj.m32(2 * far * near / (near - far));
		if (afterPack) DhGroundMeshAfterPack.meshProjection(near,far,(float)reach);
		// (unified composite: decided once a frame here; the tiers, the haze band and the far clouds then drawn in the two passes
		// after vanilla's layers, against the scene's depth per pixel; nothing of the mesh here and no depth cleared)
		compFrame = compNow;
		if (compFrame) {
			COMP_VIEW.set(camView);
			COMP_PROJ.set(proj);
			compCam = cam;
			compNear = near;
			compFar = far;
			compDip = dipNow;
			compHighSky = highSky;
			compReach = reach;
			compCurve = bend / (2 * planet);
			compArt = art;
			compHazeL = hazeL;
			compTime = (level.getGameTime() + e.getPartialTick()) / 20.0;
			compRain = level.getRainLevel(e.getPartialTick());
			System.arraycopy(fog, 0, COMP_FOG, 0, Math.min(fog.length, COMP_FOG.length));
			dhFrame = false;
			return;
		}
		// (0.1.6.9, the mesh under a shader pack: the same per-pixel decision as without one, into our frame buffer's depth; with
		// meshComposite only, the old sky-pixels-only way otherwise)
		if (packPrime && DhGroundMeshAfterPack.prime(near, far, camView, DhGroundMeshDh.ready(e.getPartialTick()))) {
			// The pack target has depth for foreground geometry. Submitted DH columns
			// also retain ownership where the depth buffer contains only sky.
			if (DhGroundConfig.meshDhCover()) shader.safeGetUniform("FarMode").set(2f);
			shader.clear();
			VertexBuffer.unbind();
		}
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		int drawn = drawTiers(shader, camView, proj, cam, afterPack);
		// ((2) with DH: what the second pass after the solid blocks needs, this frame's)
		// (user 11-24: the loaded square's edge walls and DH's sections' over our sea: the cover pass, with DH or without)
		dhFrame = !afterPack && DhGroundConfig.meshDhCover();
		dhReady = dhFrame && DhGroundMeshDh.ready(e.getPartialTick());
		if (dhFrame) {
			DH_VIEW.set(camView);
			DH_PROJ.set(proj);
			dhCam = cam;
		}
		if (afterPack) DhGroundMeshAfterPack.afterTiles(drawn);
		VertexBuffer.unbind();
		draws = drawn;
		RenderSystem.setShaderTexture(2, wasTex2);
		// (meshArt: the horizon no hard line: a band from 1 degree under it (the haze) to 1.5 over it (the sky), over the mesh's
		// far edge; Fable 11-24 b, ⑨'s band of air taken into it)
		if (art) DhGroundMeshSky.hazeBand(camView, proj, dipNow, BAND, BAND_BASE, sunSideX, reach * 0.5, 1f - highSky);
		// (⑩: the far cloud layer, after the mesh, against its depth)
		if (art && (DhGroundConfig.meshClouds() && !com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active())) DhGroundMeshClouds.draw(camView, proj, cam.x, cam.y, cam.z, DhGroundConfig.meshCloudY(), bend / (2 * planet), reach, fog, HAZE, hazeL, (level.getGameTime() + e.getPartialTick()) / 20.0, level.getRainLevel(e.getPartialTick()));
		if (afterPack) {
			double dip = dipNow;
			DhGroundMeshAfterPack.end(camView, camProj, dip, fog, bend / (2 * planet), curveFrom);
		}
		// (everything drawn after this is drawn over the mesh)
		else {
			FarFxDepth.keepLegacyDepth(near, far);
			RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
		}
		} finally {
			try {
				if (afterPack) DhGroundMeshAfterPack.abort();
			} finally {
				RenderSystem.setShaderTexture(2, wasTex2);
				try { restoreAfterDraw(wasTex0, wasTex1, wasCull, wasBlend, wasDepthTest, wasMask); }
				finally { if (afterPack) PACK_CHANNELS.restore(); }
			}
		}
	}

	private static final DhGroundPackChannels PACK_CHANNELS = new DhGroundPackChannels();
	/** The live tiers drawn (one matrix kept, set anew each tier: no allocation a tier a frame); the parts drawn. */
	private static final boolean TIER_BATCH=!Boolean.getBoolean("radar.farmesh.opt.noTierBatch");
	private static final boolean PART_CULL=!Boolean.getBoolean("radar.farmesh.opt.noPartCull");
	private static final org.joml.FrustumIntersection PART_FRUSTUM = new org.joml.FrustumIntersection();
	private static final Matrix4f PART_CLIP = new Matrix4f();
	private static float drawCurve, drawCurveFrom;
	private static long culledParts;
	private static int frameTerrainDraws, framePartDraws, frameShaderApplies, lastPartDraws, lastShaderApplies;
	private static int frameDryWaterSkips, lastDryWaterSkips;
	private static final boolean WATER_PART_CULL = !Boolean.getBoolean("radar.farmesh.opt.noWaterPartCull");
	private static final boolean WATER_PART_CACHE = !Boolean.getBoolean("radar.farmesh.opt.noWaterPartCache");
	@SuppressWarnings("unchecked")
	private static final java.util.List<DhGroundMeshPart>[] WATER_LIVE = new java.util.List[DhGroundTile.TIERS];
	private static final int[] TIER_OWNERSHIP_BINDING = new int[8], DISK_OWNERSHIP_BINDING = new int[8];
	private static int drawTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack) {
		return drawTiers(shader, camView, proj, cam, afterPack, false, false);
	}

	private static int drawTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack, boolean waterPass) {
		return drawTiers(shader, camView, proj, cam, afterPack, waterPass, true);
	}

	private static int drawTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack, boolean waterPass, boolean compositePass) {
		// ShaderInstance binds the ownership texture at unit 6. Restore both the real GL binding and
		// the game's cache, including the legacy path which has no outer DhGroundGlState transaction.
		DhGroundDhCoverageTexture.saveBinding(TIER_OWNERSHIP_BINDING);
		// The composite transaction restores its own state. Legacy passes can
		// inherit a different depth function from the preceding sky pass.
		int previousDepth = compositePass ? GL11.GL_LEQUAL : GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
		try {
			if (!DhGroundDhCoverageTexture.bindPass(shader, cam, frames, compositePass && !afterPack, waterPass)) return 0;
			org.lwjgl.opengl.GL13.glActiveTexture(TIER_OWNERSHIP_BINDING[0]);
			com.mojang.blaze3d.platform.GlStateManager._activeTexture(TIER_OWNERSHIP_BINDING[0]);
			// The depth primer binds GL directly, bypassing the cached render state.
			// Keep terrain, observations and solid proxies on the same depth attachment.
			GL11.glEnable(GL11.GL_DEPTH_TEST);
			GL11.glDepthFunc(GL11.GL_LEQUAL);
			GL11.glDepthMask(true);
			return drawOwnedTiers(shader, camView, proj, cam, afterPack, waterPass, compositePass);
		} finally {
			if (previousDepth != GL11.GL_LEQUAL) GL11.glDepthFunc(previousDepth);
			DhGroundDhCoverageTexture.restoreBinding(TIER_OWNERSHIP_BINDING);
		}
	}

	private static int drawOwnedTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack, boolean waterPass, boolean compositePass) {
		shader.safeGetUniform("FarObject").set(0f);
		DhGroundNearCoverage.bind(shader, cam);
		int drawn;
		if (TIER_BATCH && !afterPack) {
			// Only the fixed far_mesh program. Iris needs beginTier's write unlock and
			// private framebuffer rebind on every tier, including after an apply().
			int active = GlStateManager._getActiveTexture();
			DhGroundObjectQuadGpu.samplers(shader);
			if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(proj);
			try {
				shader.apply();
				frameShaderApplies++;
				// DynamicTexture.setFilter binds on the current unit. Confine that
				// side effect to the tier colour pair, never a pass-wide sampler.
				RenderSystem.activeTexture(GL13.GL_TEXTURE0);
				drawn = drawTerrainTiers(shader, camView, proj, cam, false, waterPass);
			} finally {
				try { shader.clear(); }
				finally { RenderSystem.activeTexture(active); }
			}
		} else {
			drawn = drawTerrainTiers(shader, camView, proj, cam, afterPack, waterPass);
		}
		frameTerrainDraws += drawn;
		long beforeObjects = compositePass && !waterPass ? System.nanoTime() : 0L;
		int objects = DhGroundObjectClient.draw(shader, camView, proj, cam, afterPack, waterPass, compositePass, drawCurve, drawCurveFrom);
		if (!waterPass && drawn > 0) objects += DhGroundProxies.draw(shader, camView, proj, cam, afterPack);
		if (beforeObjects != 0L) DhGroundFrameClock.GROUND_PHASES[3] += System.nanoTime() - beforeObjects;
		DhGroundFrameClock.GROUND_PHASES[4] += DhGroundObjectBatch.reused();
		drawn += objects;
		frameShaderApplies += objects - DhGroundObjectBatch.reused();
		framePartDraws+=drawn;
		return drawn;
	}

	private static int drawTerrainTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack, boolean waterPass) {
		boolean passBound = TIER_BATCH && !afterPack;
		Uniform origin = shader.getUniform("FarOrigin"), ring = shader.getUniform("FarRing"), fade = shader.getUniform("FarFade");
		boolean waterOnly = WATER_PART_CULL && waterPass;
		int drawn = 0;
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			if (LIVE[t] == null || VERTICES[t] == 0) continue;
			boolean cachedWater = waterOnly && WATER_PART_CACHE && WATER_LIVE[t] != null;
			java.util.List<DhGroundMeshPart> parts = cachedWater ? WATER_LIVE[t] : LIVE[t];
			if (cachedWater) frameDryWaterSkips += LIVE[t].size() - parts.size();
			else if (waterOnly) {
				boolean anyWater = false;
				for (DhGroundMeshPart p : parts) if (p.hasWater) { anyWater = true; break; }
				if (!anyWater) { frameDryWaterSkips += parts.size(); continue; }
			}
			if (parts.isEmpty()) continue;
			double[] o = ORIGIN[t];
			Matrix4f mv = MV.set(camView).translate((float) (o[0] - cam.x), (float) (o[1] - cam.y), (float) (o[2] - cam.z));
			boolean cull = PART_CULL && !afterPack;
			// A very distant far plane can round to a zero normal. Unnormalized
			// planes preserve its always-inside inequality instead of creating NaNs.
			if (cull) PART_FRUSTUM.set(PART_CLIP.set(proj).mul(mv), false);
			if (origin != null) origin.set((float) (o[0] - cam.x), (float) (o[1] - cam.y), (float) (o[2] - cam.z));
			if (ring != null) ring.set((float)(DhGroundTile.cell(t) * ringCells));
			if (fade != null) fade.set((float) fadeClock(), (float) LIVE_AT[t], (float) DhGroundConfig.meshFadeSeconds());
			if (DhGroundMeshBuild.debug == 2 && white != null) {
				RenderSystem.setShaderTexture(0, white.getId());
				RenderSystem.setShaderTexture(1, white.getId());
			}
			else DhGroundMeshColours.bind(t, low() && t <= from + 2);
			boolean begun = false;
			try {
				for (int index = 0; index < parts.size(); index++) {
					DhGroundMeshPart part = parts.get(index);
					if (waterOnly && !part.hasWater) { frameDryWaterSkips++; continue; }
					if (cull && part.bounds != null && !part.bounds.visible(PART_FRUSTUM, (float)(o[0]-cam.x), (float)(o[2]-cam.z), drawCurve, drawCurveFrom)) { culledParts++; continue; }
					if (!begun) {
						begun = true;
						if (passBound) {
							uploadTier(shader, mv, origin, ring, fade);
						} else {
							if (afterPack) DhGroundMeshAfterPack.beginTier(mv,proj,shader);
							else {
								// Explicit noTierBatch diagnostic path: full per-part draws.
								DhGroundObjectQuadGpu.samplers(shader);
								if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(mv);
								if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(proj);
								shader.apply();
							}
							frameShaderApplies++;
						}
					}
					part.buffer.bind();
					part.buffer.draw();
					drawn++;
					if (!TIER_BATCH) {
						begun = false;
						shader.clear();
					}
				}
			} finally {
				if (begun && !passBound) shader.clear();
			}
		}
		return drawn;
	}

	private static void uploadTier(ShaderInstance shader, Matrix4f mv, Uniform origin, Uniform ring, Uniform fade) {
		// far_mesh.json puts the two colour samplers first. setShaderTexture
		// only updates Minecraft's array; apply() already assigned the units.
		RenderSystem.bindTexture(RenderSystem.getShaderTexture(0));
		RenderSystem.activeTexture(GL13.GL_TEXTURE1);
		RenderSystem.bindTexture(RenderSystem.getShaderTexture(1));
		RenderSystem.activeTexture(GL13.GL_TEXTURE0);
		if (shader.MODEL_VIEW_MATRIX != null) {
			shader.MODEL_VIEW_MATRIX.set(mv);
			shader.MODEL_VIEW_MATRIX.upload();
		}
		if (origin != null) origin.upload();
		if (ring != null) ring.upload();
		if (fade != null) fade.upload();
	}

	/** (2) this frame: DH drawing with its depth, the mesh drawn at AFTER_SKY; its view, projection and camera kept for the second pass. */
	private static boolean dhFrame, dhReady;
	private static final Matrix4f DH_VIEW = new Matrix4f(), DH_PROJ = new Matrix4f();
	private static Vec3 dhCam;

	/**
	 * (2) after the solid blocks: the mesh again, into the frame's colour with a depth of its own, kept only where DH drew
	 * something farther off than its surface and no vanilla block is (far_mesh.fsh FarDh): DH's walls under our ground covered.
	 */
	private static void dhPass(RenderLevelStageEvent e) {
		if (!dhFrame || DhGroundMeshAfterPack.shadowPass()) return;
		dhFrame = false;
		if (!on() || level == null || Minecraft.getInstance().level != level || !groundWorld(level)) return;
		ShaderInstance shader = DhGroundMeshShader.get();
		if (shader == null || dhCam == null) return;
		boolean wasDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), wasBlend = GL11.glIsEnabled(GL11.GL_BLEND), wasMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), wasCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		int wasTex0 = RenderSystem.getShaderTexture(0), wasTex1 = RenderSystem.getShaderTexture(1);
		if (!DhGroundMeshDh.begin()) {
			DhGroundMeshDh.skipped++;
			return;
		}
		try {
		RenderSystem.disableCull();
		RenderSystem.disableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
		shader.setSampler("DhDepth", dhReady ? DhGroundMeshDh.depthTex : DhGroundMeshDh.vanillaDepth());
		shader.setSampler("McDepth", DhGroundMeshDh.vanillaDepth());
		// (w: how much farther than our surface the other's fragment must be, relative: depth's precision far off)
		shader.safeGetUniform("FarDh").set(1f, dhReady ? DhGroundMeshDh.near : 0f, DhGroundMeshDh.far, 0.002f);
		// (vanilla: the loaded square about the camera's chunk, render distance chunks each way; its planes from this frame's projection)
		Minecraft mc = Minecraft.getInstance();
		int rd = DhGroundFlightRadius.effective();
		double cx = (Math.floor(dhCam.x / 16) + 0.5) * 16, cz = (Math.floor(dhCam.z / 16) + 0.5) * 16;
		shader.safeGetUniform("FarVanillaSquare").set(rd == 0 ? 0f : (rd + 0.5f) * 16f, (float) (cx - dhCam.x), (float) (cz - dhCam.z), 0f);
		Matrix4f vp = e.getProjectionMatrix();
		float m22 = vp.m22(), m32 = vp.m32();
		shader.safeGetUniform("FarVanillaPlanes").set(m32 / (m22 - 1f), m32 / (m22 + 1f));
			drawTiers(shader, DH_VIEW, DH_PROJ, dhCam, false);
			DhGroundMeshDh.passes++;
		} finally {
			try {
				try { shader.safeGetUniform("FarDh").set(0f, 0f, 0f, 0f); }
				finally { VertexBuffer.unbind(); }
			} finally {
				try { DhGroundMeshDh.end(); }
				finally { restoreAfterDraw(wasTex0, wasTex1, wasCull, wasBlend, wasDepthTest, wasMask); }
			}
		}
	}

	/**
	 * Composite frames: where the made-up planet's curve starts (blocks from the camera): past the farthest of what Distant
	 * Horizons draws (its far plane) and vanilla's chunks (render distance, to the square's corner), so that within both the
	 * mesh is as flat as their geometry and the per-pixel comparison holds (AIRC 11-25 (1)).
	 */
	static double curveFrom(float partial) {
		double v = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0 * Math.sqrt(2);
		// Geometry is prepared before DH draws. Its configured reach may guide curvature,
		// but cannot stand in for this frame's depth texture or actual world ownership.
		return Math.max(v, DhGroundMeshDh.geometryReach());
	}

	/**
	 * The horizon's dip (radians, at most 30 degrees) for a camera h over the sea and a ground sinking by (r - from)^2 * bend / 2R
	 * past `from`: the least angle under level of (h + sink(r)) / r, at r^2 = from^2 + 2hR' (R' = R / bend). from 0: sqrt(2h bend / R),
	 * the old value exactly.
	 */
	static double dipFor(double h, double bend, double planet, double from) {
		if (!(h > 0 && bend > 0 && planet > 0) || !Double.isFinite(h) || !Double.isFinite(bend) || !Double.isFinite(planet) || !Double.isFinite(from)) return 0;
		if (from <= 0) return Math.min(Math.toRadians(30), Math.sqrt(2 * h * bend / planet));
		double rEff = planet / bend, r = Math.sqrt(from * from + 2 * h * rEff), sink = (r - from) * (r - from) / (2 * rEff);
		return Math.min(Math.toRadians(30), Math.atan((h + sink) / r));
	}

	/** Unified composite: this frame goes the two-pass way; what AFTER_SKY worked out for the passes. */
	private static boolean compFrame, compArt, cloudWaterFrame;
	private static final Matrix4f COMP_VIEW = new Matrix4f(), COMP_PROJ = new Matrix4f();
	private static final float[] COMP_FOG = new float[4];
	private static Vec3 compCam;
	private static float compNear, compFar, compHazeL, compRain, compHighSky;
	private static double compDip, compReach, compCurve, compTime;
	private static final DhGroundGlState COMP_STATE = DhGroundGlState.forComposite();
	private static final org.joml.Vector3f COMP_UP = new org.joml.Vector3f(), COMP_EAST = new org.joml.Vector3f();

	private static void latchNearBackfill() {
		nearBackfillFrame = NEAR_BACKFILL.active();
	}

	static boolean nearBackfill() { return nearBackfillFrame; }

	/** Radius-only fallback for an unavailable sampler. Loaded core policy lives in the atlas. */
	private static boolean useNearRadiusExclusion(boolean configured) {
		// With a coverage atlas, suppress only proven chunks. A nominal RD square
		// can be much larger than what was actually uploaded, even after flight stops.
		return configured && !nearBackfillFrame && !DhGroundNearCoverage.available();
	}

	/**
	 * Unified composite, pass G (water false, after vanilla's cutout layer: the ground and the sea bed) or W (after its
	 * translucent layer: the water's face, then the haze band and the far clouds). Into our frame buffer (the main colour, our
	 * depth): first the depth prime (the scene's depth, vanilla's and DH's, less the bias, DhGroundComposite.prime), then the
	 * mesh by the plain depth test. The main depth only sampled. Any failure: the rest of the frame without the mesh, then legacy.
	 */
	private static void compositePass(RenderLevelStageEvent e, boolean water) {
		// (bench B 11-25: Iris's shadow pass dispatches the solid / cutout / translucent stages too, before AFTER_SKY: never there)
		if (DhGroundMeshAfterPack.shadowPass()) {
			if (compFrame) DhGroundMeshAfterPack.shadowSkips++;
			return;
		}
		if (!compFrame || !DhGroundComposite.composite()) return;
		if (!on() || level == null || Minecraft.getInstance().level != level || !groundWorld(level)) {
			compFrame = false;
			return;
		}
		// (W ends the frame's composite: nothing of it carried into stages dispatched before the next AFTER_SKY)
		if (water) {
			compFrame = false;
			FarFxDepth.endCloudGround();
		}
		ShaderInstance shader = DhGroundMeshShader.get();
		if (shader == null || compCam == null) {
			DhGroundComposite.failed(water ? "water pass (no shader)" : "ground pass (no shader)");
			return;
		}
		long t0 = System.nanoTime();
		int pass = water ? DhGroundComposite.PASS_W : DhGroundComposite.PASS_G;
		Minecraft mc = Minecraft.getInstance();
		// (the scene's depth: the main target's; with Fabulous at W the translucent target's, which has vanilla's water in it)
		int sceneDepth = mc.getMainRenderTarget().getDepthTextureId();
		if (water && DhGroundComposite.fabulousWater) {
			com.mojang.blaze3d.pipeline.RenderTarget tt = mc.levelRenderer.getTranslucentTarget();
			if (tt != null && tt.getDepthTextureId() > 0) sceneDepth = tt.getDepthTextureId();
			else DhGroundComposite.fabulousNoTarget++;
		}
		boolean dh = DhGroundMeshDh.ready(e.getPartialTick());
		Matrix4f vp = e.getProjectionMatrix();
		float m22 = vp.m22(), m32 = vp.m32();
		COMP_VIEW.transformDirection(COMP_UP.set(0, 1, 0));
		int wasTex0 = RenderSystem.getShaderTexture(0), wasTex1 = RenderSystem.getShaderTexture(1), wasTex2 = RenderSystem.getShaderTexture(2);
		COMP_STATE.save();
		long savedAt = water ? 0L : System.nanoTime();
		boolean ok = false;
		try {
			DhGroundComposite.gpuBegin(pass);
			DhGroundComposite.bind(!water);
			// This FBO now carries W's private stencil. External stencil state belongs to its original target.
			if (COMP_STATE.stencilTest) GL11.glDisable(GL11.GL_STENCIL_TEST);
			if (!water && CumulusRenderer.active()) {
				FarWaterCloudCoverage.prepare(DhGroundComposite.width(), DhGroundComposite.height(), DhGroundComposite.terrainDepth());
				cloudWaterFrame = true;
			}
			// (water owner mask, debug: W's code from the main depth now against G's kept one, before W's prime)
			boolean owner = DhGroundComposite.owner;
			if (owner && water) DhGroundComposite.ownerPass(1, sceneDepth, m32 / (m22 - 1f), m32 / (m22 + 1f), dh ? DhGroundMeshDh.depthTex : 0, DhGroundMeshDh.near, DhGroundMeshDh.far);
			// (loaded yield: at G only; W keeps G's depth, so the mesh's water gives way there too, vanilla's own water being there)
			// At extreme altitude, vanilla's apparent loaded square is not
			// reliable proof of visible ground. Keep per-pixel depth ownership
			// but do not force a zero-depth exclusion over that square.
			// Fast near backfill also disables this radius-only zero-depth path;
			// disabling only FarVanillaSquare would leave G's zero depth in W.
			float loadedHalf = !water && useNearRadiusExclusion(DhGroundComposite.loadedYield) && compHighSky < 0.99f
				? DhGroundFlightRadius.effective() * 16f : 0f;
			COMP_VIEW.transformDirection(COMP_EAST.set(1, 0, 0));
			DhGroundComposite.prime(sceneDepth, m32 / (m22 - 1f), m32 / (m22 + 1f), vp.m00(), vp.m11(), dh ? DhGroundMeshDh.depthTex : 0, DhGroundMeshDh.near, DhGroundMeshDh.far, compNear, compFar, COMP_UP.x, COMP_UP.y, COMP_UP.z, water, COMP_EAST.x, COMP_EAST.y, COMP_EAST.z, loadedHalf);
			if (owner) {
				if (!water) DhGroundComposite.ownerPass(0, sceneDepth, m32 / (m22 - 1f), m32 / (m22 + 1f), dh ? DhGroundMeshDh.depthTex : 0, DhGroundMeshDh.near, DhGroundMeshDh.far);
				int texture = DhGroundComposite.ownerTexture();
				if (texture != 0) shader.setSampler("FarOwner", texture);
			}
			// (the prime's program and textures were bound past the game's caches: those told to bind afresh)
			shader.clear();
			VertexBuffer.unbind();
			RenderSystem.disableCull();
			RenderSystem.disableBlend();
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(GL11.GL_LEQUAL);
			RenderSystem.depthMask(true);
			shader.safeGetUniform("FarPass").set(water ? 2f : 1f);
			// Composite and DH depth may use different resolutions. Keep the screen scale per pass.
			if (dh) shader.setSampler("DhDepth", DhGroundMeshDh.depthTex);
			shader.safeGetUniform("FarDh").set(0f, dh ? 1f : 0f, 1f / DhGroundComposite.width(), 1f / DhGroundComposite.height());
			if (water && cloudWaterFrame) FarWaterCloudCoverage.begin();
			long preparedAt = water ? 0L : System.nanoTime();
			int drawnParts = drawTiers(shader, COMP_VIEW, COMP_PROJ, compCam, false, water);
			if (!water) {
				DhGroundFrameClock.GROUND_PHASES[0] += savedAt - t0;
				DhGroundFrameClock.GROUND_PHASES[1] += preparedAt - savedAt;
				DhGroundFrameClock.GROUND_PHASES[2] += System.nanoTime() - preparedAt;
			}
			boolean repairWater = water && cloudWaterFrame && drawnParts > 0;
			if (water && cloudWaterFrame) FarWaterCloudCoverage.restrictToWater();
			VertexBuffer.unbind();
			shader.safeGetUniform("FarPass").set(0f);
			// G draws the horizon underneath the early clouds. W erased that horizon only on
			// actual water writes, so stencil confines the second haze draw and cloud repair there.
			boolean drawHaze = water ? !cloudWaterFrame || repairWater : cloudWaterFrame;
			if (compArt && drawHaze) {
				DhGroundMeshSky.hazeBand(COMP_VIEW, COMP_PROJ, compDip, BAND, BAND_BASE, sunSideX, compReach * 0.5, DhGroundConfig.meshSky() && mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? 1f - compHighSky : 1f);
			}
			if (water && compArt && DhGroundConfig.meshClouds() && !CumulusRenderer.active()) {
				if (cloudWaterFrame) FarWaterCloudCoverage.restore();
				DhGroundMeshClouds.draw(COMP_VIEW, COMP_PROJ, compCam.x, compCam.y, compCam.z, DhGroundConfig.meshCloudY(), compCurve, compReach, COMP_FOG, HAZE, compHazeL, compTime, compRain);
			}
			if (repairWater && CumulusRenderer.active()) {
				int coverage = FarWaterCloudCoverage.finishMask();
				CumulusRenderer.repairFarWater(e, coverage, DhGroundComposite.terrainDepth());
			}
			if (water && cloudWaterFrame) FarWaterCloudCoverage.restore();
			if (owner && water) DhGroundComposite.ownerOverlay();
			DhGroundComposite.gpuEnd(pass);
			if (!water) DhGroundFrameClock.GROUND_PHASES[5] += System.nanoTime() - t0;
			ok = true;
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH composite: {} pass threw {}", water ? "water" : "ground", ex.toString());
		} finally {
			try {
				if (water && cloudWaterFrame) FarWaterCloudCoverage.restore();
				try { shader.safeGetUniform("FarPass").set(0f); }
				finally { VertexBuffer.unbind(); }
			} finally {
				try {
					COMP_STATE.restore();
					COMP_STATE.syncCaches();
				} finally {
					try { RenderSystem.setShaderTexture(2, wasTex2); }
					finally {
						restoreAfterDraw(wasTex0, wasTex1, COMP_STATE.cull, COMP_STATE.blend, COMP_STATE.depthTest, COMP_STATE.depthMask);
						long ns = System.nanoTime() - t0;
						if (!water) FRAME_BUDGET.ground(ns);
						DhGroundComposite.cpu(pass, ns);
						DhGroundFrameClock.sub(water ? DhGroundFrameClock.COMP_W : DhGroundFrameClock.COMP_G, ns);
					}
				}
			}
		}
		if (ok && !water) FarFxDepth.opaqueGround(compNear, compFar);
		if (ok && !water && cloudWaterFrame) FarFxDepth.publishCloudGround(DhGroundComposite.terrainDepth(), compNear, compFar);
		if (ok && water) FarFxDepth.publish(DhGroundComposite.terrainDepth(), compNear, compFar);
		if (!ok) {
			compFrame = false;
			DhGroundComposite.failed(water ? "water pass" : "ground pass");
		}
	}

	/**
	 * The caps and mask as found, through RenderSystem and forced: GL may have been set past the game's cache in between (the
	 * shader-pack path's raw state restore, the depth prime), and a RenderSystem call whose cache already holds the value is
	 * skipped: bench D 11-25 found depth test left off after AFTER_LEVEL that way (on with the mesh off). Each one first set the
	 * other way, then as found, so the call reaches GL and the cache agrees.
	 */
	/** This frame's arrival (arrive) has run: by the render stage, or by the render tick's end as a fallback. */
	private static boolean arrivedThisFrame;
	static long arriveFallbacks;

	/**
	 * The tiles' arrival, apart from drawing (AIRC 11-25 (2), server session): the drawn tiles worked out, out-of-date tiers
	 * handed to the filling thread, coloured tiles taken in and finished parts uploaded. Once a frame, render thread with GL:
	 * from the render stage that draws the mesh, or else from the render tick's end, so that tiles come whichever way (or
	 * whether) the mesh is drawn this frame (a shader pack's path reached only at AFTER_LEVEL, its shadow pass returning early).
	 */
	private static void arrive(Vec3 cam) {
		if (arrivedThisFrame) return;
		arrivedThisFrame = true;
		FRAME_BUDGET.begin();
		if (askDue && order.length != 0) {
			askDue = false;
			long a0 = System.nanoTime();
			ask(a0, a0 + FRAME_BUDGET.askAllowance());
			long elapsed = System.nanoTime() - a0;
			FRAME_BUDGET.charge(elapsed);
			DhGroundFrameClock.sub(DhGroundFrameClock.ASK, elapsed);
		}
		// (Fable 11-23: the drawn tiles are worked out off the render thread, on what there is now (the tiles had as they change;
		// the other sets are replaced whole, never changed); the answer is taken the next frame it is there. At most ten a second)
		long cv0 = System.nanoTime();
		Object[] done;
		synchronized (READY_GATE) {
			done = coverDone;
			coverDone = null;
		}
		if (done != null) {
			// A retired world's result cannot release the current world's
			// in-flight job. Keep the current live coverage on worker failure.
			if ((Integer) done[1] == generation) {
				coverBusy = false;
				LongLinkedOpenHashSet d = (LongLinkedOpenHashSet) done[0];
				if (d != null) {
					int changedTiers = (Integer) done[3];
					for (int tier = 0; tier < DhGroundTile.TIERS; tier++) {
						if ((changedTiers & (1 << tier)) != 0) changed(tier);
					}
					if (changedTiers != 0) prunePending = true;
					drawn = d;
					coverWorkNanos += (Long) done[2];
					coverWorkMost = Math.max(coverWorkMost, (Long) done[2]);
				} else redrawSoon = true;
			}
		}
		if (redrawSoon && !coverBusy && System.nanoTime() - lastRedraw > REDRAW_EVERY) {
			redrawSoon = false;
			lastRedraw = System.nanoTime();
			long r0 = System.nanoTime();
			Set<Long> had = HAVE.keySet(), w = wanted, sp = split, before = drawn;
			LongOpenHashSet[] live = LIVE_KEYS.clone();
			int tp = top, g = generation;
			coverBusy = true;
			if (coverer == null) coverer = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
				Thread th = new Thread(r, "radaraddon-far-mesh-cover");
				th.setDaemon(true);
				th.setPriority(Thread.NORM_PRIORITY - 1);
				return th;
			});
			try {
			coverer.execute(() -> {
				if (g != generation) return;
				long c0 = System.nanoTime();
				LongLinkedOpenHashSet d = null;
				int changedTiers = 0;
				try {
					d = new LongLinkedOpenHashSet(com.yourname.radaraddon.dhground.DhGroundCover.drawn(w, sp, had::contains, before, k -> {
						LongOpenHashSet in = live[DhGroundTile.keyTier(k)];
						return in != null && in.contains(k);
					}, tp));
					changedTiers = com.yourname.radaraddon.dhground.DhGroundCover.changedTiers(before, d);
				} catch (RuntimeException ex) {
					d = null;
					RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: cover calculation failed; keeping live coverage", ex);
				} finally {
					synchronized (READY_GATE) {
						if (g == generation) coverDone = new Object[] {d, g, System.nanoTime() - c0, changedTiers};
					}
				}
			});
			} catch (RuntimeException rejected) {
				coverBusy = false;
				redrawSoon = true;
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: cover submission failed", rejected);
			}
			long rt = System.nanoTime() - r0;
			redraws++;
			redrawNanos += rt;
			redrawMost = Math.max(redrawMost, rt);
		}
		// (the drawn tiles taken and handed over again: their render-thread time, P2)
		DhGroundFrameClock.sub(DhGroundFrameClock.COVER, System.nanoTime() - cv0);
		// out-of-date tiers handed to the filling thread; one finished buffer uploaded a frame
		long buildNow = System.nanoTime();
		if (!DhGroundMemoryGuard.baseRoom() || (DhGroundMemoryGuard.critical() && !BASE.compact())
				|| (BASE.compact() && !BASE.buildDue(buildNow))) {
			buildHeld++; // Keep DIRTY set. Drain already completed uploads below.
		} else if (BASE.compact() || lowCruise || DhGroundMemoryGuard.pressure() != 0 || DhGroundMemoryGuard.slow(buildNow)) {
			// Bound new tier builds; rotate to prevent starvation of outer tiers.
			boolean busy=false;
			for (boolean b : BUILDING) if(b) { busy=true; break; }
			if (!busy && READY.isEmpty()) {
				for(int i=0;i<DhGroundTile.TIERS;i++) {
					int t=(cruiseBuildLane+i)%DhGroundTile.TIERS;
					if(!DIRTY[t] || !buildRetryReady(t, buildNow)) continue;
					DIRTY[t]=false;
					cruiseBuildLane=(t+1)%DhGroundTile.TIERS;
					if (BASE.compact()) BASE.built(buildNow);
					fill(t,cam);
					break;
				}
			} else buildHeld++;
		} else {
			for (int t = 0; t < DhGroundTile.TIERS; t++) {
				if (!DIRTY[t] || BUILDING[t] || !buildRetryReady(t, buildNow)) continue;
				DIRTY[t] = false;
				fill(t, cam);
			}
		}
		upload();
	}

	// Every few seconds sample actual published terrain keys, not the combined
	// object+terrain draw count. Five points around the view axis at each range.
	private static void logHorizon() {
		var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		Vec3 pos = camera.getPosition();
		double yaw = Math.toRadians(camera.getYRot());
		double dx = -Math.sin(yaw), dz = Math.cos(yaw);
		StringBuilder coverage = new StringBuilder();
		for (int range = 512; range <= 4096; range *= 2) {
			int n = 0;
			for (int i = -2; i <= 2; i++) {
				double side = range * 0.25 * i;
				if (DhGroundHorizon.resident(pos.x + range * dx - side * dz,
						pos.z + range * dz + side * dx, DhGroundMesh::live)) n++;
			}
			if (coverage.length() > 0) coverage.append(',');
			coverage.append(range).append('=').append(n).append("/5");
		}
		RadarAddonMod.LOGGER.info("[FarMeshHorizon] frames={} baseDraws={} objectDraws={} pending={} previewReady={} viewBuffers={} elapsedMs={} compact={} room={}",
				worldFrames, frameTerrainDraws, framePartDraws - frameTerrainDraws, colourPending(), TO_PUT.baseWaiting(),
				coverage, worldFirstAsk == 0 ? -1 : (System.nanoTime() - worldFirstAsk) / 1_000_000L, BASE.compact(), DhGroundMemoryGuard.baseRoom());
	}

	@SubscribeEvent
	public static void finishComparison(net.minecraftforge.event.GameShuttingDownEvent event) {
		DhGroundFrameTrace.endComparison();
	}

	@SubscribeEvent
	public static void onRenderTick(net.minecraftforge.event.TickEvent.RenderTickEvent e) {
		if (e.phase == net.minecraftforge.event.TickEvent.Phase.START)
			DhGroundFrameTrace.comparisonTick(Minecraft.getInstance());
		if (!DhGroundConfig.legacyTerrain()) return;
		if (e.phase == net.minecraftforge.event.TickEvent.Phase.START) {
			DhGroundMeshAfterPack.frameStart();
			lastPartDraws=framePartDraws; lastShaderApplies=frameShaderApplies;
			if (level != null && level == Minecraft.getInstance().level) {
				worldParts += lastPartDraws;
				worldFrames++;
				if (worldFrames == 30 || worldFrames == 60 || worldFrames == 240 || worldFrames == 360) logHorizon();
				if (worldFrames == 120 || worldFrames == 600 || worldFrames % 1800 == 0) {
					logHorizon();
					RadarAddonMod.LOGGER.info("[FarMeshFlight] frames={} {}{}", worldFrames, DhGroundObjectClient.flightStatus(), DhGroundFrameClock.flightStats());
					var main = Minecraft.getInstance().getMainRenderTarget();
					RadarAddonMod.LOGGER.info("[FarMeshWorld] generation={} frames={} asked={} answered={} tiles={} parts={} last={} composite={} target={}/{} size={}x{} coverage={}",
						generation, worldFrames, worldAsked, worldAnswered, HAVE.size(), worldParts, lastPartDraws,
						DhGroundComposite.composite(), main.frameBufferId, main.getColorTextureId(), main.width, main.height,
						DhGroundDhCoverageTexture.status());
				}
			}
			lastDryWaterSkips=frameDryWaterSkips;
			frameTerrainDraws=framePartDraws=frameShaderApplies=frameDryWaterSkips=0;
			return;
		}
		if (e.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
		boolean did = arrivedThisFrame;
		arrivedThisFrame = false;
		if (did) return;
		Minecraft mc = Minecraft.getInstance();
		if (level == null || mc.level != level || !on() || !atlasModeMatches() || !groundWorld(level) || DhGroundMeshShader.get() == null) return;
		long t0 = DhGroundFrameClock.start();
		try {
			arriveFallbacks++;
			arrive(mc.gameRenderer.getMainCamera().getPosition());
			arrivedThisFrame = false;
			VertexBuffer.unbind();
		} finally {
			DhGroundFrameClock.end(DhGroundFrameClock.RENDER, t0);
		}
	}

	private static void restoreAfterDraw(int wasTex0, int wasTex1, boolean wasCull, boolean wasBlend, boolean wasDepthTest, boolean wasMask) {
		RenderSystem.setShaderTexture(0, wasTex0);
		RenderSystem.setShaderTexture(1, wasTex1);
		if (wasCull) {
			RenderSystem.disableCull();
			RenderSystem.enableCull();
		} else {
			RenderSystem.enableCull();
			RenderSystem.disableCull();
		}
		if (wasBlend) {
			RenderSystem.disableBlend();
			RenderSystem.enableBlend();
		} else {
			RenderSystem.enableBlend();
			RenderSystem.disableBlend();
		}
		if (wasDepthTest) {
			RenderSystem.disableDepthTest();
			RenderSystem.enableDepthTest();
		} else {
			RenderSystem.enableDepthTest();
			RenderSystem.disableDepthTest();
		}
		RenderSystem.depthMask(!wasMask);
		RenderSystem.depthMask(wasMask);
	}

	/** The fog disk (see onRender): 2000 km about the camera at sea level, made once. */
	private static void drawDisk(RenderLevelStageEvent e, Vec3 cam, ShaderInstance shader, ClientLevel on) {
		shader.safeGetUniform("FarNearOrigin").set(0f, 0f, 0f);
		DhGroundDhCoverageTexture.saveBinding(DISK_OWNERSHIP_BINDING);
		try {
		if (!DhGroundDhCoverageTexture.bindBackground(shader)) return;
		org.lwjgl.opengl.GL13.glActiveTexture(DISK_OWNERSHIP_BINDING[0]);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(DISK_OWNERSHIP_BINDING[0]);
		if (disk == null) {
			BufferBuilder bb = new BufferBuilder(1 << 12);
			bb.begin(VertexFormat.Mode.TRIANGLES, DhGroundMeshShader.FORMAT);
			int n = 64;
			float r = 2_000_000f;
			for (int k = 0; k < n; k++) {
				double a0 = 2 * Math.PI * k / n, a1 = 2 * Math.PI * (k + 1) / n;
				// (a sea grey-blue near by; the fog makes it the sky's colour far off)
				bb.vertex(0, 0, 0).uv(0, 0).color(255, 0, 0, 255).normal(0f, 1f, 0f).uv2(0, -1).endVertex();
				bb.vertex((float) (Math.cos(a1) * r), 0, (float) (Math.sin(a1) * r)).uv(0, 0).color(255, 0, 0, 255).normal(0f, 1f, 0f).uv2(0, -1).endVertex();
				bb.vertex((float) (Math.cos(a0) * r), 0, (float) (Math.sin(a0) * r)).uv(0, 0).color(255, 0, 0, 255).normal(0f, 1f, 0f).uv2(0, -1).endVertex();
			}
			// (a white texel: the disk's colour is its own)
			white = new net.minecraft.client.renderer.texture.DynamicTexture(1, 1, false);
			white.getPixels().setPixelRGBA(0, 0, 0xFFFFFFFF);
			white.upload();
			// (the disk's own colour, a sea grey-blue, from a texel: the vertex colour is light and shade now, far_mesh.fsh)
			diskTex = new net.minecraft.client.renderer.texture.DynamicTexture(1, 1, false);
			diskTex.getPixels().setPixelRGBA(0, 0, 0xFFA87C5E);
			diskTex.upload();
			disk = new VertexBuffer(VertexBuffer.Usage.STATIC);
			disk.bind();
			disk.upload(bb.end());
			VertexBuffer.unbind();
		}
		// (near 1: with 256 the sea plane nearer than 256 blocks was clipped away, low down the vanilla sky's black showed below
		// it: h100 frame 38, black from 21.8 deg below the horizon, atan(100 / 256) = 21.3 deg. No depth test: no precision lost)
		float far = 4_000_000f, near = 1f;
		Matrix4f proj = new Matrix4f(e.getProjectionMatrix());
		proj.m22((far + near) / (near - far));
		proj.m32(2 * far * near / (near - far));
		Matrix4f mv = new Matrix4f(e.getPoseStack().last().pose()).translate(0, (float) (on.getSeaLevel() - cam.y), 0);
		RenderSystem.setShaderTexture(0, diskTex.getId());
		RenderSystem.setShaderTexture(1, diskTex.getId());
		disk.bind();
		disk.drawWithShader(mv, proj, shader);
		VertexBuffer.unbind();
		} finally {
			DhGroundDhCoverageTexture.restoreBinding(DISK_OWNERSHIP_BINDING);
		}
	}

	/**
	 * Tier t's band toward tier t + 1 (none for the coarsest drawn): the box its wanted tiles cover (a ring's outside is a square
	 * of tier t + 1's tiles), 35% of its ring's width (half its reach) wide (seamless LOD 2, Fable 11-24: was an eighth of the reach), and the tier t + 1 tiles there are (a copy: read on the filling
	 * thread).
	 */
	private static DhGroundMeshBand band(int t, Set<Long> wanted, int from, int top, boolean low, boolean detail, int cells) {
		if (t >= top) return null;
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
		for (long key : wanted) {
			if (DhGroundTile.keyTier(key) != t) continue;
			minX = Math.min(minX, DhGroundTile.keyX(key));
			maxX = Math.max(maxX, DhGroundTile.keyX(key));
			minZ = Math.min(minZ, DhGroundTile.keyZ(key));
			maxZ = Math.max(maxZ, DhGroundTile.keyZ(key));
		}
		if (minX > maxX) return null;
		Map<Long, DhGroundTile> coarse = new HashMap<>();
		for (DhGroundTile tile : HAVE.values()) if (tile.tier == t + 1) coarse.put(tile.key(), tile);
		double size = DhGroundTile.size(t);
		return new DhGroundMeshBand(minX * size, (maxX + 1) * size, minZ * size, (maxZ + 1) * size, DhGroundTile.cell(t) * cells * 0.175, coarse,
			low && t + 1 <= from + 2, detail && t + 1 <= from + 1);
	}

	/** Low enough for faces a cell and hard-edged colour in the nearest tiers: the finest tier drawn at most 64 blocks a cell (to about 1.5 km up). */
	private static boolean low() {
		return from <= 3;
	}

	/** Tier t's buffer anew, from the tiles of it there are, filled on the filling thread (vertices relative to an origin near the camera: floats). */
	private static void fill(int t, Vec3 cam) {
		// (stutter 11-24: the tier's origin kept while the camera is within ORIGIN_KEEP of it, so a part whose tiles did not change
		// comes out the same bytes and its buffer on the GPU is kept: uploadOne(); floats stay finer than a millimetre out there)
		double[] was = ORIGIN[t];
		boolean keep = was != null && was[1] == level.getSeaLevel() && Math.abs(was[0] - cam.x) < ORIGIN_KEEP && Math.abs(was[2] - cam.z) < ORIGIN_KEEP;
		double ox = keep ? was[0] : Math.floor(cam.x), oy = level.getSeaLevel(), oz = keep ? was[2] : Math.floor(cam.z);
		// (the three nearest drawn tiers: a face a cell, strong slope light; the rest smooth; user 11-23)
		// (Fable 11-23: high up the nearest tiers are the coarsest, a face a 512-block cell is a field of hard squares; the colour is
		// the texture's now, so up there it is all smooth, the texture LINEAR)
		boolean detail = !BASE.compact() && DhGroundConfig.meshDetail() && t <= from + 1, flat = !BASE.compact() && low() && t <= from + 2;
		// (only references handed over: the drawn and wanted sets are replaced whole, never changed; HAVE is concurrent)
		Set<Long> d = drawn, w = wanted;
		int fromNow = from, topNow = top, cells = ringCells;
		boolean lowNow = !BASE.compact() && low(), detailNow = !BASE.compact() && DhGroundConfig.meshDetail();
		int g = generation;
		BUILDING[t] = true;
		BUILD_SINCE[t] = System.nanoTime();
		if (filler == null) filler = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
			Thread th = new Thread(r, "radaraddon-far-mesh");
			th.setDaemon(true);
			th.setPriority(Thread.NORM_PRIORITY - 1);
			return th;
		});
		try {
		filler.execute(() -> {
			// (AIRC review 11-24: an error anywhere in the build hands back a failure, so the tier is never left "being built")
			try {
				build(t, d, w, fromNow, topNow, lowNow, detailNow, cells, flat, detail, ox, oy, oz, g);
			} catch (Throwable ex) {
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: a tier could not be built", ex);
				publishReady(g, new Object[] {t, g, FAILED});
			}
		});
		} catch (RuntimeException rejected) {
			BUILDING[t] = false;
			BUILD_SINCE[t] = 0;
			DIRTY[t] = true;
			BUILD_RETRY_AT[t] = System.nanoTime() + DhGroundUploadRecovery.RETRY_NS;
			RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: tier build submission failed", rejected);
		}
	}

	private static void publishReady(int g, Object[] entry) {
		boolean accepted;
		synchronized (READY_GATE) {
			accepted = g == generation;
			if (accepted) READY.add(entry);
		}
		if (!accepted && entry.length != 3) {
			if (entry[1] != null) ((BufferBuilder.RenderedBuffer) entry[1]).release();
			FREE.add((BufferBuilder) entry[6]);
		}
	}

	/** A failed build (READY's entry {tier, generation, FAILED}). */
	private static final Object FAILED = new Object();
	private static final boolean[] DRAIN_FAILED = new boolean[DhGroundTile.TIERS];
	private static final long[] BUILD_RETRY_AT = new long[DhGroundTile.TIERS];
	// A throwing upload may leave native memory ownership unknown. Do not repeatedly
	// allocate into that failure mode; retain the previous live tier until a mesh reset.
	private static final boolean[] UPLOAD_BLOCKED = new boolean[DhGroundTile.TIERS];
	private static boolean buildRetryReady(int t, long now) {
		return !UPLOAD_BLOCKED[t] && DhGroundUploadRecovery.retryReady(BUILD_RETRY_AT[t], now);
	}
	private static long uploadFailures, uncertainUploadOwnership;
	private static void abortStaging(int t, boolean drain) {
		if (STAGING[t] != null) {
			if (LIVE[t] != null) STAGING[t].removeIf(LIVE[t]::contains);
			close(STAGING[t], false);
			STAGING[t] = null;
		}
		DRAIN_FAILED[t] = drain;
		BUILDING[t] = drain;
		if (!drain) {
			BUILD_SINCE[t] = 0;
			BUILD_RETRY_AT[t] = System.nanoTime() + DhGroundUploadRecovery.RETRY_NS;
		}
		DIRTY[t] = true;
	}

	/** Tier t's parts, on the filling thread (fill()). */
	private static void build(int t, Set<Long> d, Set<Long> w, int fromNow, int topNow, boolean lowNow, boolean detailNow, int cells, boolean flat, boolean detail, double ox, double oy, double oz, int g) {
		{
			long al = DhGroundFrameClock.threadAllocated();
			// (stutter 11-24: parts by place, PART_SIDE x PART_SIDE tiles each, not by the order the set gives: an unchanged place
			// is an unchanged part, kept on the GPU, and a change goes up as the parts about it, not the whole tier)
			if(g!=generation) return;
			Map<Long, java.util.List<DhGroundTile>> groups = new java.util.LinkedHashMap<>();
			Map<Long, DhGroundTile> byKey = new HashMap<>();
			for (long key : d) {
				DhGroundTile tile = HAVE.get(key);
				if (tile == null || tile.tier != t) continue;
				long group = SMALL_DETAIL && detail && !flat
                        ? DhGroundPartGrouping.detailed(tile.tx, tile.tz)
                        : DhGroundPartGrouping.key(tile.tx,tile.tz,COARSE_BATCH && t>=fromNow+3 && !flat && !detail);
                groups.computeIfAbsent(group, k -> new java.util.ArrayList<>()).add(tile);
				byKey.put(tile.key(), tile);
			}
			LongOpenHashSet keys = new LongOpenHashSet(byKey.keySet());
			DhGroundMeshBand band = band(t, w, fromNow, topNow, lowNow, detailNow, cells);
			int parts = Math.max(1, groups.size());
			double[] origin = {ox, oy, oz};
			java.util.Iterator<Map.Entry<Long, java.util.List<DhGroundTile>>> each = groups.entrySet().iterator();
			java.util.function.LongPredicate has=byKey::containsKey;
			java.util.function.LongFunction<DhGroundTile> lookup=byKey::get;
			for (int part = 0; part < parts; part++) {
				if(g!=generation) break;
				long t0 = System.nanoTime();
				int quads = 0; // (vertices since v7's triangles)
				boolean[] waterWritten = {false};
				Map.Entry<Long, java.util.List<DhGroundTile>> grp = each.hasNext() ? each.next() : null;
				BufferBuilder bb = FREE.poll();
				if (bb == null) bb = new BufferBuilder(1 << 16);
				bb.begin(VertexFormat.Mode.TRIANGLES, DhGroundMeshShader.FORMAT);
				try {
					// (the same order within a part every time: the same bytes for the same tiles)
					if (grp != null) {
						grp.getValue().sort(java.util.Comparator.comparingLong(DhGroundTile::key));
						for (DhGroundTile tile : grp.getValue()) quads += DhGroundMeshBuild.tile(bb, tile, ox, oy, oz, flat, detail, has, band, FIRST_LIVE.getOrDefault(tile.key(), DhGroundMeshBuild.FADE_NEW), DhGroundMeshTruth.morph(tile), lookup, waterWritten);
					}
				} catch (RuntimeException ex) {
					// A partial tile can contain incomplete triangles and invalid
					// material metadata. Never publish it as a successful part.
					try {
						bb.end().release();
						FREE.add(bb);
					} catch (RuntimeException cleanup) {
						ex.addSuppressed(cleanup);
					}
					throw ex; // outer build handler sends FAILED; live tier stays intact
				}
				BufferBuilder.RenderedBuffer done = bb.end();
				long gk = grp == null ? Long.MIN_VALUE : grp.getKey();
				if (quads == 0) {
					// (nothing in it: no buffer to upload; the part is still counted, so the tier swaps when the rest are up)
					done.release();
					publishReady(g, new Object[] {t, null, origin, 0, g, System.nanoTime() - t0, bb, parts, keys, gk, 0L, byKey, true, part == parts - 1});
				} else {
					long hash;
					DhGroundPartBounds bounds;
					DhGroundIndexed packed;
					try {
						hash = DhGroundMeshPart.hash(done.vertexBuffer());
						bounds = DhGroundPartBounds.read(done.vertexBuffer(), DhGroundMeshShader.FORMAT.getVertexSize());
						packed = DhGroundMeshShader.FORMAT.getVertexSize()==32 && INDEXED
								? DhGroundIndexed.pack(done.vertexBuffer()) : null;
					}
					catch (RuntimeException ex) {
						done.release();
						FREE.add(bb);
						throw ex;
					}
					publishReady(g, new Object[] {t, done, origin, quads, g, System.nanoTime() - t0, bb, parts, keys, gk, hash, byKey, waterWritten[0], part == parts - 1, bounds, packed});
				}
			}
			DhGroundFrameClock.workerAllocated(al);
		}
	}

	/** One finished part a frame to the GPU (render thread); a tier's parts all up, they replace the ones drawn. */
	/** Render-thread time a frame for uploads (Fable 11-23: as many as fit, at least one; a real card at 60+ fps takes many). */
	private static final long UPLOAD_BUDGET = 1_500_000L, UPLOAD_SLOW_MOST = 20_000_000L;
	private static final Matrix4f MV = new Matrix4f();
	/** Longest: buffer made or reused, bound and uploaded, unbound (ns); most vertices in one part. */
	private static final long[] STEP_MOST = new long[4];
	/** Buffers of swapped-out parts, used again (not deleted and made anew every swap). */
	private static final java.util.ArrayDeque<DhGroundRetiredBuffer> VB_FREE = new java.util.ArrayDeque<>();
	// One fence per retirement batch, shared by its pooled buffers. A zero-time
	// poll never waits on the GPU; allocate a fresh VBO if the oldest is busy.
	private static final boolean INDEXED = !Boolean.getBoolean("radar.farmesh.opt.noIndexed");
	private static final boolean FENCED_REUSE = !Boolean.getBoolean("radar.farmesh.opt.noFencedReuse");
	private static long fenceBusy, fenceFailed, fenceReused, retireErrors;
	static void retirementError(RuntimeException ex) {
		if (++retireErrors == 1) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: GPU retirement failed; not reusing the affected buffer", ex);
	}
	private static void closeRetiredBuffer(DhGroundTerrainBuffer buffer) {
		try { buffer.close(); }
		catch (RuntimeException ex) { retirementError(ex); }
	}
	private static DhGroundTerrainBuffer takeRetired() {
		DhGroundRetiredBuffer old=VB_FREE.peek();
		if (old==null || frames-old.frame()<VB_WAIT) return null;
		DhGroundRetireFence fence=old.fence();
		if (fence!=null && !fence.ready) {
			if (fence.lastBusyFrame == frames) return null;
			int result;
			try { result=org.lwjgl.opengl.GL32.glClientWaitSync(fence.sync,0,0L); }
			catch (RuntimeException ex) {
				retirementError(ex);
				result=org.lwjgl.opengl.GL32.GL_WAIT_FAILED;
			}
			if (result==org.lwjgl.opengl.GL32.GL_TIMEOUT_EXPIRED) { fence.lastBusyFrame=frames; fenceBusy++; return null; }
			if (result!=org.lwjgl.opengl.GL32.GL_ALREADY_SIGNALED && result!=org.lwjgl.opengl.GL32.GL_CONDITION_SATISFIED) {
				VB_FREE.remove();
				closeRetiredBuffer(old.buffer());
				fence.release();
				fenceFailed++;
				return null;
			}
			fence.ready=true;
		}
		VB_FREE.remove();
		if(fence!=null) { fence.release(); fenceReused++; }
		return old.buffer();
	}
	private static void drainRetired() {
		DhGroundRetiredBuffer old;
		while ((old=VB_FREE.poll())!=null) {
			closeRetiredBuffer(old.buffer());
			if(old.fence()!=null) old.fence().release();
		}
	}
	/** When each tile came (for come -> on screen: the last LAT_KEPT delays, ns). */
	private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap CAME = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
	// A completed worker result can publish a fade timestamp after its tile was evicted.
	private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet ABSENT_LIVE = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
	private static final int LAT_KEPT = 1024;
	private static final long[] LAT = new long[LAT_KEPT];
	private static int latN;
	/** How much coarser than wanted the drawn ground is within 1 km of the camera (tiers; Fable 11-23: "flat must be sharp"). */
	private static double nearNow, nearSum, nearMost;
	private static long nearSamples;

	/** Finished parts to the GPU within UPLOAD_BUDGET (at least one); a tier's parts all up, they replace the ones drawn. */
	private static void upload() {
		long start = System.nanoTime();
		texturesMade = false;
		// (water at night 11-24: the real water's light this frame, for the shader: DhGroundWaterLight)
		ShaderInstance sh = DhGroundMeshShader.get();
		if (sh != null) {
			float[] wl = DhGroundWaterLight.now(Minecraft.getInstance(), Minecraft.getInstance().getFrameTime());
			sh.safeGetUniform("FarWaterLight").set(wl[0], wl[1], wl[2]);
			sh.safeGetUniform("FarWaterDiag").set((float) waterDiag);
		}
		// (what the frame has spent already, its tick (the rings) above all, comes off the budget; a quarter of it at least)
		long budget = Math.max(UPLOAD_BUDGET / 4, UPLOAD_BUDGET - DhGroundFrameClock.spent());
		// (candidate blocker A, AIRC 11-25: one budget, in this order: the floor above; frames of 50 ms and more (median of the
		// last 8) 2 % of the frame, at least UPLOAD_BUDGET, at most UPLOAD_SLOW_MOST, the frame's other spending not taken off
		// (the tiers' parts share this budget and the quota does not count them: without it a slow frame uploaded one part, the
		// water session 11-25); then the quota by time (quota(): as many tiles a second as come, the backlog in about 2 s, by the
		// measured cost of a put) up to the frame's cap: 2 ms under 50 ms frames, else max(4 ms, 2 %), 20 ms at most)
		long whole = DhGroundFrameClock.wholeMedian();
		if (whole >= 50_000_000L) budget = Math.max(UPLOAD_BUDGET, Math.min(UPLOAD_SLOW_MOST, whole / 50));
		budget = quota(budget, whole);
		long lastWhole=DhGroundFrameClock.lastWhole();
		if (lastWhole<=0) recoveryUntil=0;
		else if (LAND_PACER) {
			long hold=DhGroundUploadPacer.recoveryHold(lastWhole,whole,Math.hypot(wayX,wayZ),traceBacklog);
			if (hold>0) recoveryUntil=Math.max(recoveryUntil,start+hold);
		}
		uploadPressure=LAND_PACER && (DhGroundUploadPacer.pressured(lastWhole,whole,start<landingUntil) || DhGroundUploadPacer.sustained(lastWhole,whole) || start<recoveryUntil || lowCruise);
		int terrainPressure = com.yourname.radaraddon.world.TerrainPacing.renderPressure(start);
        if (terrainPressure != 0) {
            uploadPressure = true;
            budget = Math.min(budget, terrainPressure == 2 ? 400_000L : 800_000L);
        }
        if (lowCruise && uploadPressure) cruisePacedFrames++;
		tracePaced=uploadPressure;
		if(uploadPressure) { budget=DhGroundUploadPacer.budget(budget,DhGroundFrameClock.spent()); pressuredFrames++; }
		// Existing pressure controls can tighten, but never raise, the shared frame ceiling.
		budget = Math.min(budget, FRAME_BUDGET.uploadAllowance());
		putThisFrame = 0;
		colourNsThisFrame = 0;
		DhGroundMeshColours.beginUploads(budget);
		// Keep colour atlas publication atomic; reserve time rather than leaving stale GPU texels.
		long laneBudget=FLUSH_RESERVE ? DhGroundUploadPacer.laneBudget(budget,flushEstimateNs) : budget;
		// Shared across all lane calls this frame, not restarted each put.
		colourIntakeLeft = colourCleanupLeft = readyScanLeft = QUEUE_BUDGET ? (uploadPressure ? 64 : 256) : Integer.MAX_VALUE;
		try {
			// Resume at the next lane even if the last operation consumed all the time.
			laneDeadline = start + laneBudget;
			int misses = 0;
			boolean proxies = terrainPressure < 2 && FRAME_BUDGET.allowPreviewUpload();
			int steps = terrainPressure == 2 ? 4 : terrainPressure == 1 ? 8 : 64;
			while (misses < 5 && steps-- > 0 && System.nanoTime() < laneDeadline) {
				int lane = uploadLane;
				uploadLane = DhGroundUploadPacer.next(uploadLane, 5);
				if (lane == 4) {
					if (proxies) { proxies = false; DhGroundProxies.upload(frames); }
					misses++;
					continue;
				}
				boolean did = lane == 0 ? DhGroundMeshColours.canPut() && colourTimed() :
						lane == 1 ? uploadTimed() : lane == 2 ? DhGroundMeshColours.canPut() && DhGroundMeshTruth.colourStep() :
						DhGroundObjectClient.uploadStep();
				misses = did ? 0 : misses + 1;
			}
		} finally { uploadPressure=false; }
		// (candidate blocker A: this frame's puts to the GPU at once, a row of blocks an upload; counted with the colours)
		long f0 = System.nanoTime();
		long bytes = DhGroundMeshColours.flush();
		long f1 = System.nanoTime();
		FRAME_BUDGET.charge(f1 - start);
		if (bytes > 0) {
			flushEstimateNs=DhGroundUploadPacer.flushEstimate(flushEstimateNs,f1-f0);
			flushMaxNs=Math.max(flushMaxNs,f1-f0); if(f1-f0>=4_000_000L) flushSlow++;
		}
		DhGroundFrameClock.sub(DhGroundFrameClock.COLOURS, f1 - f0);
		if (bytes > 0) DhGroundFrameClock.uploaded(bytes);
		if (putThisFrame > 0) putCost = putCost == 0 ? (double) (colourNsThisFrame + f1 - f0) / putThisFrame : 0.9 * putCost + 0.1 * (colourNsThisFrame + f1 - f0) / putThisFrame;
		colourNsThisFrame = 0;
		// (FM2-0 §2: what is still waiting at the frame's end)
		int dirty = 0;
		for (boolean d : DIRTY) if (d) dirty++;
		traceBacklog=READY.size()+COLOURED.size()+TO_PUT.size()+COLOURING.size()+dirty;
		DhGroundFrameClock.backlog(traceBacklog);
	}

	private static boolean colourTimed() {
		long t0 = System.nanoTime();
		boolean r = colourOne();
		long d = System.nanoTime() - t0;
		DhGroundFrameClock.sub(DhGroundFrameClock.COLOURS, d);
		colourNsThisFrame += d;
		DhGroundMeshColours.queueTime(d);
		return r;
	}

	/**
	 * Candidate blocker A (AIRC 11-25, a quota by time): at any frame rate as many tiles a second put in as come, and the
	 * backlog worked off over BACKLOG_S. The frame's budget raised to what that needs (the tiles waiting to be put and those
	 * coming a second, times the measured cost of a put with its share of the flush, putCost) up to the frame's cap: under 50 ms
	 * frames QUOTA_FAST (the stutter task's p99 2 ms), from 50 ms on P2's max(4 ms, 2 % of the frame), 20 ms at most. Never
	 * lowered below `budget`. Render thread.
	 */
	private static final long QUOTA_FAST = 2_000_000L, QUOTA_SLOW_FLOOR = 4_000_000L;
	private static final double BACKLOG_S = 2.0;
	private static int putThisFrame;
	private static long colourNsThisFrame, cameSecondAt = System.nanoTime(), cameThisSecond;
	/** EMA: ns a put costs (its colours put, its share of the flush); tiles coming a second (into the colour threads' results). */
	private static double putCost, comeRate;
	static final java.util.concurrent.atomic.AtomicLong COLOURED_IN = new java.util.concurrent.atomic.AtomicLong();

	private static long quota(long budget, long whole) {
		long now = System.nanoTime();
		if (now - cameSecondAt >= 1_000_000_000L) {
			long n = COLOURED_IN.getAndSet(0);
			double r = n * 1e9 / (now - cameSecondAt);
			comeRate = comeRate == 0 ? r : 0.7 * comeRate + 0.3 * r;
			cameSecondAt = now;
		}
		if (putCost <= 0 || whole <= 0 || !DhGroundConfig.meshPutQuota()) return budget;
		double frameS = whole / 1e9, waiting = TO_PUT.size() + COLOURED.size();
		long need = (long) ((comeRate * frameS + waiting * Math.min(1.0, frameS / BACKLOG_S)) * putCost);
		long cap = whole >= 50_000_000L ? Math.min(UPLOAD_SLOW_MOST, Math.max(QUOTA_SLOW_FLOOR, whole / 50)) : QUOTA_FAST;
		return Math.max(budget, Math.min(cap, need));
	}

	private static long swapNow;

	private static boolean uploadTimed() {
		long t0 = System.nanoTime();
		swapNow = 0;
		boolean r = uploadOne();
		long elapsed = System.nanoTime() - t0;
        com.yourname.radaraddon.world.TerrainPacing.upload(elapsed);
        DhGroundFrameClock.sub(DhGroundFrameClock.UPLOAD, elapsed - swapNow);
		if (swapNow > 0) DhGroundFrameClock.sub(DhGroundFrameClock.SWAP, swapNow);
		return r;
	}

	/** Parts a side, tiles (PART_TILES a part at most); how far the camera goes from a tier's origin before the origin is moved. */
	/** v7 (11-25): parts 2 x 4 tiles (triangles, some fans: about three times the vertices a tile), so one upload stays as small as before. */
	private static final int PART_SIDE = 4, PART_SIDE_X = 2;
	// Larger groups only as an opt-in experiment until upload tails are measured.
	private static final boolean SMALL_DETAIL=!Boolean.getBoolean("radar.farmesh.opt.noSmallDetail");
    private static final boolean COARSE_BATCH=Boolean.getBoolean("radar.farmesh.opt.coarseBatch");
	@SuppressWarnings("unchecked")
	private static final Map<Long,DhGroundMeshPart>[] LIVE_GROUPS=new Map[DhGroundTile.TIERS];
	private static final double ORIGIN_KEEP = 2048;
	/** Frames a swapped-out buffer waits before it is filled again (stutter 11-24: one the GPU may still be drawing from). */
	private static final int VB_WAIT = 3;
	private static long partsKept;


	/** The live part of tier t at place `group` whose bytes were `hash`, drawn from `origin`; null if none. */
	private static DhGroundMeshPart same(int t, long group, long hash, double[] origin) {
		if (LIVE[t] == null || ORIGIN[t] == null || !java.util.Arrays.equals(ORIGIN[t], origin)) return null;
		Map<Long,DhGroundMeshPart> index=LIVE_GROUPS[t];
		DhGroundMeshPart p=index==null?null:index.get(group);
		return p!=null && p.hash==hash?p:null;
	}

	/** One part up (empty ones on the way take no time). False: nothing was waiting. */
	private static boolean uploadOne() {
		Object[] r;
		boolean uploadedPart = false;
		long t0 = System.nanoTime();
		// Reused/stale/empty parts still have CPU costs. Bound their scan.
		int scans = 0;
        while (readyScanLeft > 0 && System.nanoTime() < laneDeadline && (!uploadPressure || scans == 0 || System.nanoTime() - t0 < 250_000L)
                && (r = READY.poll()) != null) {
            scans++;
			readyScanLeft--;
			int t = (Integer) r[0];
			if (r.length == 3) {
				// (a failed build: what of it went up let go (not the parts kept from the live one), the tier built again)
				if ((Integer) r[1] != generation) continue;
				buildFailed++;
				abortStaging(t, false);
				continue;
			}
			BufferBuilder.RenderedBuffer done = (BufferBuilder.RenderedBuffer) r[1];
			BufferBuilder bb = (BufferBuilder) r[6];
			if ((Integer) r[4] != generation) {
				if (done != null) done.release();
				FREE.add(bb);
				continue;
			}
			boolean lastPart = (Boolean) r[13];
			if (DRAIN_FAILED[t]) {
				if (done != null) done.release();
				FREE.add(bb);
				if (lastPart) abortStaging(t, false);
				continue;
			}
			if (STAGING[t] == null) STAGING[t] = new java.util.ArrayList<>();
			DhGroundMeshPart kept = done == null ? null : same(t, (Long) r[9], (Long) r[10], (double[]) r[2]);
			if (kept != null) {
				// (the same bytes as the part drawn there now: that buffer goes on, nothing uploaded)
				done.release();
				done = null;
				STAGING[t].add(kept);
				partsKept++;
			} else if (done != null) {
				// (each step timed: where the upload's longest frames go, round 7: 8 ms at most)
				long p0 = System.nanoTime();
				DhGroundTerrainBuffer vb = null;
				boolean enteredUpload = false, completedUpload = false;
				try {
					vb = takeRetired();
					if (vb == null) vb = new DhGroundTerrainBuffer();
					long p1 = System.nanoTime();
					DhGroundIndexed packed = (DhGroundIndexed)r[15];
					long bytes = packed==null ? done.vertexBuffer().remaining() : packed.bytes();
					int vertexCount = packed==null ? done.drawState().vertexCount() : packed.vertices();
					long p2;
					try {
						enteredUpload = true;
						vb.upload(done,packed);
						completedUpload = true;
						DhGroundFrameClock.uploaded(bytes);
						p2 = System.nanoTime();
					} finally {
						VertexBuffer.unbind();
					}
					long p3 = System.nanoTime();
					STEP_MOST[0] = Math.max(STEP_MOST[0], p1 - p0);
					STEP_MOST[1] = Math.max(STEP_MOST[1], p2 - p1);
					STEP_MOST[2] = Math.max(STEP_MOST[2], p3 - p2);
					STEP_MOST[3] = Math.max(STEP_MOST[3], (long) vertexCount);
					STAGING[t].add(new DhGroundMeshPart(vb, vertexCount, (Long) r[9], (Long) r[10], (Boolean) r[12], r.length > 14 ? (DhGroundPartBounds)r[14] : null));
				} catch (RuntimeException failure) {
					if (vb != null) closeRetiredBuffer(vb);
					// Before upload we own the CPU buffer. After a successful
					// upload it is consumed. A throwing modded upload has unknown
					// ownership: never double-release or return its builder to FREE.
					switch (DhGroundUploadRecovery.cpu(enteredUpload, completedUpload)) {
						case RELEASE_AND_RECYCLE -> {
							try { done.release(); FREE.add(bb); }
							catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
						}
						case RECYCLE -> FREE.add(bb);
						case QUARANTINE -> {
							uncertainUploadOwnership++;
							UPLOAD_BLOCKED[t] = true;
							RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: tier {} upload ownership uncertain; retries paused until mesh reset", t);
						}
					}
					if (++uploadFailures == 1) RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: part upload failed; retaining live tier", failure);
					abortStaging(t, DhGroundUploadRecovery.drain(lastPart));
					return false;
				}
			} else STAGING[t].add(null);
			FREE.add(bb);
			rebuildNanos += (Long) r[5];
			rebuildMost = Math.max(rebuildMost, (Long) r[5]);
			if (STAGING[t].size() == (Integer) r[7]) {
				long s0 = System.nanoTime();
				// (the parts kept on in the new build are not let go)
				int keptParts = 0;
				// Invalidate before touching the old live list, even if retirement throws.
				WATER_LIVE[t] = null;
				if (LIVE[t] != null) {
					// Parts have identity equality. Replace quadratic list membership
					// with a temporary identity set, preserving exactly which VBOs live.
					Set<DhGroundMeshPart> staged = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
					staged.addAll(STAGING[t]);
					for (DhGroundMeshPart p : LIVE[t]) if (staged.contains(p)) keptParts++;
					LIVE[t].removeIf(staged::contains);
				}
				close(LIVE[t]);
				java.util.List<DhGroundMeshPart> up = new java.util.ArrayList<>();
				int vertices = 0;
				for (DhGroundMeshPart p : STAGING[t]) {
					if (p == null) continue;
					up.add(p);
					vertices += p.vertices;
				}
				LIVE[t] = up;
				// Material membership is immutable for the uploaded buffers; build the filtered list only at swap.
				if (WATER_PART_CACHE) {
					java.util.List<DhGroundMeshPart> wet = new java.util.ArrayList<>();
					for (DhGroundMeshPart p : up) if (p.hasWater) wet.add(p);
					WATER_LIVE[t] = wet;
				}
				Map<Long,DhGroundMeshPart> index=new HashMap<>();
				for(DhGroundMeshPart p:up) index.put(p.group,p);
				LIVE_GROUPS[t]=index;
				STAGING[t] = null;
				LongOpenHashSet nowLive = (LongOpenHashSet) r[8];
				long seen = System.nanoTime();
				for (var it = nowLive.iterator(); it.hasNext(); ) {
					long k = it.nextLong();
					if (CAME.containsKey(k)) LAT[latN++ % LAT_KEPT] = seen - CAME.remove(k);
				}
				LIVE_KEYS[t] = nowLive;
				int liveNow = fadeNow();
				LIVE_AT[t] = liveNow;
				for (long k : nowLive) {
					if (FIRST_LIVE.putIfAbsent(k, liveNow) == null && !REQUEST_HAVE.contains(k)) ABSENT_LIVE.add(k);
				}
				// (FM2-1b: the tiles this buffer drew, and the morphs it carries, from now; DhGroundMeshTruth)
				@SuppressWarnings("unchecked")
				Map<Long, DhGroundTile> drew = (Map<Long, DhGroundTile>) r[11];
				DhGroundMeshTruth.swapped(t, drew, liveNow);
				// (colour blocks of tiles gone from this tier, kept while its old buffer drew them, given back now)
				for (Iterator<Long> it = RELEASE_LATER.iterator(); it.hasNext(); ) {
					long k = it.next();
					if (DhGroundTile.keyTier(k) != t || nowLive.contains(k)) continue;
					it.remove();
					if (!HAVE.containsKey(k)) DhGroundMeshColours.release(k);
				}
				// (tiles waiting for this tier's to be live may leave now)
				redrawSoon = true;
				VERTICES[t] = vertices;
				ORIGIN[t] = (double[]) r[2];
				BUILDING[t] = false;
				BUILD_SINCE[t] = 0;
				BUILD_RETRY_AT[t] = 0;
				rebuilds++;
				long st = System.nanoTime() - s0;
				swapNow += st;
				swaps++;
				swapNanos += st;
				swapMost = Math.max(swapMost, st);
				DhGroundFrameClock.swapped(t, up.size(), keptParts, vertices, st);
				// (not the upload's: counted apart)
				t0 += st;
			}
			if (done != null) { uploadedPart = true; break; }
		}
		if (!uploadedPart) return false;
		long took = System.nanoTime() - t0;
		uploads++;
		uploadNanos += took;
		uploadMost = Math.max(uploadMost, took);
		return true;
	}

	/** Come -> on screen delays kept: {median, p95} ms, or null. */
	private static double[] latency() {
		int n = Math.min(latN, LAT_KEPT);
		if (n == 0) return null;
		long[] a = java.util.Arrays.copyOf(LAT, n);
		java.util.Arrays.sort(a);
		return new double[] {a[n / 2] / 1e6, a[Math.min(n - 1, (int) (n * 0.95))] / 1e6};
	}

	/**
	 * Within 1 km of the camera (tile middles), how many tiers coarser than wanted the tile on screen there is, on average:
	 * the wanted one live and drawn 0, its parent drawn in its stead 1, and so on (finer ones left from a merge count 0; none at
	 * all is not counted here: holes() has those).
	 */
	private static void near(Vec3 cam) {
		double sum = 0;
		int n = 0;
		for (long k : ringPlan.keys()) {
			int t = DhGroundTile.keyTier(k);
			if (Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(k)) - cam.x), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(k)) - cam.z)) > 1000) continue;
			int up = -1;
			for (long p = k; p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) {
				if (drawn.contains(p) && live(p)) {
					up = DhGroundTile.keyTier(p) - t;
					break;
				}
			}
			if (up < 0) {
				// (finer ones there from a merge: as sharp)
				if (!drawn.contains(k)) {
					boolean finer = false;
					for (int c = 0; c < 4 && t > 0 && !finer; c++) {
						long child = DhGroundTile.child(k, c);
						finer = drawn.contains(child) && live(child);
					}
					if (finer) up = 0;
				}
				if (up < 0) continue;
			}
			sum += up;
			n++;
		}
		if (n == 0) return;
		nearNow = sum / n;
		nearSum += nearNow;
		nearSamples++;
		nearMost = Math.max(nearMost, nearNow);
	}

	private static void close(java.util.List<DhGroundMeshPart> parts) {
		close(parts, true);
	}
	private static void close(java.util.List<DhGroundMeshPart> parts, boolean recycle) {
		if (parts == null) return;
		DhGroundRetireFence fence=null;
		boolean attempted=false;
		for (DhGroundMeshPart p : parts) {
			if (p == null) continue;
			if (recycle && VB_FREE.size() < 64) {
				if (FENCED_REUSE && !attempted) {
					attempted=true;
					long sync=0;
					try { sync=org.lwjgl.opengl.GL32.glFenceSync(org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE,0); }
					catch (RuntimeException ex) { retirementError(ex); }
					if(sync!=0) fence=new DhGroundRetireFence(sync);
					else fenceFailed++;
				}
				// Fence allocation failure: delete rather than guess GPU completion.
				if(FENCED_REUSE && fence==null) { closeRetiredBuffer(p.buffer); continue; }
				if(fence!=null) fence.refs++;
				VB_FREE.add(new DhGroundRetiredBuffer(p.buffer,frames,fence));
			} else closeRetiredBuffer(p.buffer);
		}
	}

	static void forget() {
		usingAfterPack = usingComposite = false;
		DhGroundProxies.reset();
		DhGroundObjectClient.forget();
		compFrame = dhFrame = dhReady = false;
		compCam = dhCam = null;
		arrivedThisFrame = false;
		worldFrames = frameTerrainDraws = framePartDraws = frameShaderApplies = frameDryWaterSkips = 0;
		worldParts = 0;
		cloudWaterFrame = false;
		DhGroundComposite.release();
		DhGroundMeshDh.releaseWorld();
		DhGroundMeshAfterPack.release(); // never reuse another world's fog history or target captures
		DhGroundMeshClouds.release();
		DhGroundSkyGpu.release();
		synchronized (READY_GATE) { generation++; coverDone = null; }
		Object[] r;
		while ((r = READY.poll()) != null) {
			if(r.length==3) continue; // failed-build marker, not a buffer
			if (r[1] != null) ((BufferBuilder.RenderedBuffer) r[1]).release();
			FREE.add((BufferBuilder) r[6]);
		}
		java.util.Arrays.fill(BUILDING, false);
		java.util.Arrays.fill(DRAIN_FAILED, false);
		java.util.Arrays.fill(BUILD_RETRY_AT, 0);
		java.util.Arrays.fill(UPLOAD_BLOCKED, false);
		java.util.Arrays.fill(BUILD_SINCE, 0);
		FarFxDepth.release();
		HAVE.clear();
		REQUEST_HAVE.clear();
		ringSnapshot = null;
		RELEASE_LATER.clear();
		ASKED.clear();
		wanted = new LongOpenHashSet();
		split = new LongOpenHashSet();
		BASE.clear();
		RINGS.invalidate(); ringPlan = null; ringReuseHits = 0; ringCells = 0; prunePending = true;
		colourDemand=new DhGroundColourDemand(Set.of(),Set.of()); cancelledColours=0;
		drawn = new LongLinkedOpenHashSet();
		EVER_ASKED.clear();
		FIRST_LIVE.clear();
		ABSENT_LIVE.clear();
		DhGroundL1Feed.forget(); // invalidate worker publication before clearing queue
		DhGroundMacroLod.releaseTexture();
		DhGroundMeshTruth.forget();
		groundless = false;
		worldAsked = worldAnswered = 0;
		FRAME_BUDGET.reset();
		askDue = false;
		lastCam = null;
		wayX = wayZ = 0;
		NEAR_BACKFILL.reset();
		nearBackfillFrame = false;
		landingUntil=recoveryUntil=0; uploadLane=0; uploadPressure=false; pressuredFrames=0;
		flushEstimateNs=0; colourNsThisFrame=0; putCost=comeRate=0;
		COLOURED_IN.set(0); cameSecondAt=System.nanoTime();
		lowCruise=cruisePressure=false; requestHeld=duplicateAnswers=cruisePacedFrames=buildHeld=flushSlow=flushMaxNs=0;
		cruiseBuildLane=peakColourPending=0;
		tracePaced=false; traceBacklog=0;
		java.util.Arrays.fill(LIVE_KEYS, null);
		coverBusy = false;
		drainRetired();
		COLOURED.clear();
		TO_PUT.reset();
		COLOURING.clear();
		CAME.clear();
		latN = 0;
		nearNow = nearSum = nearMost = 0;
		nearSamples = 0;
		order = new long[0];
		LOOKS.clear();
		DhGroundMeshColours.clear();
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			// (a part kept on from the live build is in both: let go once)
			if (STAGING[t] != null && LIVE[t] != null) STAGING[t].removeIf(LIVE[t]::contains);
			close(LIVE[t], false);
			close(STAGING[t], false);
			LIVE[t] = STAGING[t] = null;
			WATER_LIVE[t] = null;
			LIVE_GROUPS[t]=null;
			VERTICES[t] = 0;
			DIRTY[t] = false;
		}
		// Defensive final drain; world teardown itself does not pool buffers.
		drainRetired();
		DhGroundNearCoverage.reset();
		DhGroundDhCoverageTexture.reset();
		level = null;
	}

	static boolean shaderPack() {
		return com.yourname.radaraddon.client.ShaderPipelineCompat.confirmedPackInUse();
	}

	@SubscribeEvent
	public static void onCommands(RegisterClientCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("radar_farmesh")
			.then(Commands.literal("on").executes(c -> {
				DhGroundClient.selectTerrainMode("legacy");
				c.getSource().sendSuccess(() -> Component.literal(DhPoiClient.status() + (shaderPack() && !DhGroundConfig.meshWithShaders() ? "; " + PACK_NOTE : "")), false);
				return 1;
			}))
			.then(Commands.literal("off").executes(c -> {
				DhGroundClient.selectTerrainMode("native");
				c.getSource().sendSuccess(() -> Component.literal(DhPoiClient.status()), false);
				return 1;
			}))
			.then(Commands.literal("debug").then(Commands.argument("mode", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3)).executes(c -> {
				DhGroundMeshBuild.debug = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "mode");
				java.util.Arrays.fill(DIRTY, true);
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH debug " + DhGroundMeshBuild.debug + " (0 off, 1 full light, 2 no texture, 3 ground the server called water (sea bed above the sea) in red)"), false);
				return 1;
			})))
			.then(Commands.literal("polish").then(Commands.argument("enabled", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
				boolean enabled = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "enabled");
				DhGroundConfig.setMeshPolish(enabled);
				c.getSource().sendSuccess(() -> Component.literal("[FarMesh] " + (enabled ? "已开启精细远景" : "已恢复上一版远景") + "，需启用 legacy 和 visual"), false);
				return 1;
			})))
			.then(Commands.literal("visual").then(Commands.argument("enabled", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
				boolean enabled = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "enabled");
				DhGroundConfig.setMeshVisualUpgrade(enabled);
				c.getSource().sendSuccess(() -> Component.literal("[FarMesh] 远景视觉升级" + (enabled ? "已开启" : "已回退") + "，仅在 legacy 模式生效"), false);
				return 1;
			})))
			.then(Commands.literal("selfcheck")
				.then(Commands.literal("route").executes(c -> {
					String r = DhGroundSelfCheck.start(true, 0);
					c.getSource().sendSuccess(() -> Component.literal(r), false);
					return 1;
				}))
				.then(Commands.literal("watch").then(Commands.argument("minutes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 60)).executes(c -> {
					String r = DhGroundSelfCheck.start(false, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "minutes"));
					c.getSource().sendSuccess(() -> Component.literal(r), false);
					return 1;
				}))))
			.then(Commands.literal("holes").executes(c -> {
				Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
				String h = holes(at, true);
				c.getSource().sendSuccess(() -> Component.literal(h.length() > 600 ? h.substring(0, 600) + "..." : h), false);
				return 1;
			}))
			// (FM2-1a: what Distant Horizons' own terrain data gives here, against the loaded real chunks; DhGroundDhProbe)
			.then(Commands.literal("dhprobe").executes(c -> {
				String r = DhGroundDhProbe.start(8);
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] " + r), false);
				return 1;
			}).then(Commands.argument("spacing", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 4096)).executes(c -> {
				String r = DhGroundDhProbe.start(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "spacing"));
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] " + r), false);
				return 1;
			})))
			// (WATER-0: where the mesh's water shows; 0 off, see far_mesh.fsh FarWaterDiag)
			.then(Commands.literal("waterdiag").then(Commands.argument("mode", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 6)).executes(c -> {
				waterDiag = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "mode");
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH waterdiag " + waterDiag + " (0 off; 1 the mesh's water magenta; 2 the mesh's water left out; 3 the mesh's water black; 4 the mesh's sea bed cyan; 5 the mesh's sea bed left out; 6 owner view: the mesh's water blue, its sea bed cyan, with /radar_farmesh composite owner true)"), false);
				return 1;
			})))
			// (unified composite: force a legacy reason for its test (none: lift it); the top-face bias on / off; the bias)
			.then(Commands.literal("composite")
				.then(Commands.literal("gpu").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
					DhGroundComposite.gpuTiming = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] GPU 分段计时" + (DhGroundComposite.gpuTiming ? "已开启" : "已关闭")), false);
					return 1;
				})))
				.then(Commands.literal("force").then(Commands.argument("reason", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
					String r = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "reason");
					boolean known = DhGroundComposite.force(r);
					c.getSource().sendSuccess(() -> Component.literal(known ? "[DhGround] FAR-MESH composite forced: " + r : "[DhGround] FAR-MESH composite: no such reason (" + String.join(", ", DhGroundComposite.FORCE_NAMES) + ")"), false);
					return known ? 1 : 0;
				})))
				.then(Commands.literal("topface").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
					DhGroundComposite.topFace = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite top-face bias " + (DhGroundComposite.topFace ? "on" : "off")), false);
					return 1;
				})))
				.then(Commands.literal("bias").then(Commands.argument("floor", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 64)).then(Commands.argument("rel", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 0.1)).executes(c -> {
					DhGroundComposite.biasFloor = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "floor");
					DhGroundComposite.biasRel = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "rel");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite bias max(" + DhGroundComposite.biasFloor + ", " + DhGroundComposite.biasRel + " x distance)"), false);
					return 1;
				}))))
				.then(Commands.literal("packprime").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
					DhGroundComposite.packPrime = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite with a shader pack: " + (DhGroundComposite.packPrime ? "primed (per pixel against the pack's depth and DH's)" : "the pack's sky pixels only (as before)")), false);
					return 1;
				})))
				.then(Commands.literal("yield").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
					DhGroundComposite.loadedYield = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite loaded yield " + (DhGroundComposite.loadedYield ? "on (pass G: the mesh gives way to vanilla's ground in the loaded square whatever its height)" : "off (by distance)")), false);
					return 1;
				})))
				.then(Commands.literal("waterclear").then(Commands.argument("blocks", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 16)).executes(c -> {
					DhGroundComposite.waterClear = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "blocks");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite: the mesh's water kept only " + DhGroundComposite.waterClear + " blocks or more over the scene"), false);
					return 1;
				})))
				.then(Commands.literal("owner").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
					DhGroundComposite.owner = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite water owner mask " + (DhGroundComposite.owner ? "on (overlay: magenta vanilla water, no vanilla sea bed; green with one; yellow DH in front. Sampler FarOwner: bit 0 vanilla translucent, bit 1 DH, bit 2 vanilla empty at G)" : "off")), false);
					return 1;
				})))
				.then(Commands.literal("topbias").then(Commands.argument("floor", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 64)).then(Commands.argument("rel", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0, 0.1)).executes(c -> {
					DhGroundComposite.topFloor = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "floor");
					DhGroundComposite.topRel = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "rel");
					c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH composite top faces: the mesh kept only " + DhGroundComposite.topFloor + " blocks over them (vertically) and " + DhGroundComposite.topRel + " x distance nearer"), false);
					return 1;
				})))))
			.then(Commands.literal("trace")
				.then(Commands.literal("start").executes(c -> {
					String r=DhGroundFrameTrace.startManual();
					c.getSource().sendSuccess(()->Component.literal(r),false);
					return 1;
				}).then(Commands.literal("stacks").executes(c -> {
					String r=DhGroundFrameTrace.startManual(true);
					c.getSource().sendSuccess(()->Component.literal(r),false);
					return 1;
				})))
				.then(Commands.literal("stop").executes(c -> {
					String r=DhGroundFrameTrace.stopManual();
					c.getSource().sendSuccess(()->Component.literal(r),false);
					return 1;
				})))
			.then(Commands.literal("heap").executes(c -> {
				c.getSource().sendSuccess(()->Component.literal("[DhGround] heap report: one full collection first, the game may pause a moment"),false);
				String r=DhGroundHeapReport.write();
				c.getSource().sendSuccess(()->Component.literal(r),false);
				return 1;
			}))
			.then(Commands.literal("rebind").executes(c -> {
				// Keep uploaded geometry and terrain demand. Only rebuild private render targets.
				DhGroundComposite.release();
				DhGroundMeshDh.releaseWorld();
				DhGroundMeshAfterPack.release();
				compFrame = dhFrame = dhReady = cloudWaterFrame = false;
				FarFxDepth.release();
				worldFrames = 0;
				worldParts = 0;
				c.getSource().sendSuccess(() -> Component.literal("[FarMesh] 已重置远景合成目标，保留地形缓存"), false);
				return 1;
			}))
			.then(Commands.literal("resetstats").executes(c -> {
				DhGroundFrameClock.reset();
				for (int dt = 0; dt < DhGroundTile.TIERS; dt++) { DhGroundMeshColours.WATER_TEXELS.set(dt, 0); DhGroundMeshColours.UNKNOWN_TEXELS.set(dt, 0); DhGroundMeshColours.GUESSED_TEXELS.set(dt, 0); }
				c.getSource().sendSuccess(() -> Component.literal("[DhGround] FAR-MESH frame and allocation figures started again"), false);
				return 1;
			}))
			.then(Commands.literal("status").executes(c -> {
				c.getSource().sendSuccess(() -> Component.literal(status()), false);
				return 1;
			})));
	}

	/** Seconds the oldest of these start times has been waiting (0: none). */
	private static double oldest(java.util.Collection<Long> since) {
		long now = System.nanoTime(), most = 0;
		for (long s : since) most = Math.max(most, now - s);
		return most / 1e9;
	}

	private static int building() {
		int n = 0;
		for (boolean b : BUILDING) if (b) n++;
		return n;
	}

	public static String status() {
		if (!DhGroundConfig.legacyTerrain()) return DhPoiClient.status();
		int verts = 0;
		StringBuilder by = new StringBuilder();
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			verts += VERTICES[t];
			if (VERTICES[t] > 0) by.append(' ').append(DhGroundTile.cell(t)).append("m:").append(VERTICES[t]);
		}
		return String.format(Locale.ROOT, "[DhGround] FAR-MESH %s; tiers %d..%d (cells %d..%d m), out to %d km; wanted %d: come %d, on screen (live) %d; tiles had %d (stand-ins and leaving ones too); asked %d, answered %d; vertices %d (%s); draw calls %d; buffers filled off the render thread %d (%.2f ms each, %.2f ms at most), uploaded on it %d (%.2f ms each, %.2f ms at most: making %.2f, uploading %.2f, unbinding %.2f; %d vertices a part at most); tiers swapped %d (%.2f ms each, %.2f ms at most); drawn tiles worked out %d times (on the render thread %.2f ms each, %.2f ms at most; off it %.2f ms each, %.2f ms at most); texture blocks overwritten while had %d, none free %d; come -> on screen %s; within 1 km coarser than wanted by %.2f tiers now, %.2f on average (%d looks), %.2f at most%s",
			on() ? "on" : "off", from, top, DhGroundTile.cell(from), DhGroundTile.cell(top), DhGroundConfig.meshKm(), wanted.size(), wantedCome(), wantedLive(), HAVE.size(), asked, answered, verts, by.toString().trim(), draws,
			rebuilds, rebuilds == 0 ? 0 : rebuildNanos / 1e6 / rebuilds, rebuildMost / 1e6, uploads, uploads == 0 ? 0 : uploadNanos / 1e6 / uploads, uploadMost / 1e6, STEP_MOST[0] / 1e6, STEP_MOST[1] / 1e6, STEP_MOST[2] / 1e6, STEP_MOST[3], swaps, swaps == 0 ? 0 : swapNanos / 1e6 / swaps, swapMost / 1e6, redraws, redraws == 0 ? 0 : redrawNanos / 1e6 / redraws, redrawMost / 1e6, redraws == 0 ? 0 : coverWorkNanos / 1e6 / redraws, coverWorkMost / 1e6, DhGroundMeshColours.overwrites, DhGroundMeshColours.slotsFull, latency() == null ? "-" : String.format(Locale.ROOT, "median %.0f ms, p95 %.0f ms", latency()[0], latency()[1]), nearNow, nearSamples == 0 ? 0 : nearSum / nearSamples, nearSamples, nearMost, (!DhGroundConfig.mesh() || !shaderPack() ? "" : DhGroundConfig.meshWithShaders() ? DhGroundMeshAfterPack.status() : "; " + PACK_NOTE) + (net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons") ? "; Distant Horizons: " + DhGroundMeshDh.status() : "") + "; " + DhGroundComposite.status() + "; " + DhGroundMeshColours.depthStatus() + String.format(Locale.ROOT, "; arrival: %d coloured waiting (%d to put, wanted first), last taken in %.1f s ago, %d frames by the render tick (no drawing stage reached); put quota: a put %.3f ms with its share of the flush, %.0f tiles a second coming, %d flushes in %d uploads %.1f MB", COLOURED.size(), TO_PUT.size(), (System.nanoTime() - colourCallAt) / 1e9, arriveFallbacks, putCost / 1e6, comeRate, DhGroundMeshColours.flushes, DhGroundMeshColours.flushUploads, DhGroundMeshColours.flushBytes / 1e6) + "; flight guard " + FLIGHT_GUARD + " cruise " + lowCruise + " pressure " + cruisePressure + " paced " + cruisePacedFrames + " requests held " + requestHeld + " duplicate replies " + duplicateAnswers + " build held " + buildHeld + " peak colour pending " + peakColourPending + " slow texture flushes " + flushSlow + " max flush ms " + (flushMaxNs/1e6) + "; flush reserve " + FLUSH_RESERVE + " estimate ms " + (flushEstimateNs/1e6) + "; ring reuse " + RING_REUSE + " hits " + ringReuseHits + "; DH L1 isolation " + ISOLATE_DH_L1 + "; landing pacer pressured frames " + pressuredFrames + "; stale scene skips " + DhGroundMeshAfterPack.staleSceneSkips + "; tier draws/applies last frame " + lastPartDraws + "/" + lastShaderApplies + "; fenced VBO reuse " + FENCED_REUSE + " reused " + fenceReused + " busy polls " + fenceBusy + " failed " + fenceFailed + " retirement exceptions " + retireErrors + "; upload failures " + uploadFailures + " uncertain CPU ownership " + uncertainUploadOwnership + " blocked tiers " + java.util.Arrays.toString(UPLOAD_BLOCKED) + "; tier batch " + TIER_BATCH + "; dry water-pass parts skipped last frame " + lastDryWaterSkips + " (cull " + WATER_PART_CULL + ")" + DhGroundMeshClouds.status() + DhGroundSkyGpu.status() + "; coarse group experiment " + COARSE_BATCH + "; stale colour results skipped " + cancelledColours)
			+ String.format(Locale.ROOT, "; colours worked out off the render thread %d (%.2f ms each, %.2f ms at most), put in on it %d (%.2f ms each, %.2f ms at most), being worked out %d (the longest waiting %.1f s), failed %d; tiers being built %d (the longest waiting %.1f s), builds failed %d; parts kept on the GPU unchanged %d",
				coloured, coloured == 0 ? 0 : colourNanos / 1e6 / coloured, colourMost / 1e6, commits, commits == 0 ? 0 : commitNanos / 1e6 / commits, commitMost / 1e6, COLOURING.size(), oldest(COLOURING.values()), colourFailed, building(), oldest(java.util.Arrays.stream(BUILD_SINCE).filter(x -> x != 0).boxed().toList()), buildFailed, partsKept)
			+ String.format(Locale.ROOT, "; v7 cells built %d, as four triangles %d (%.1f%%)", DhGroundMeshBuild.CELLS.get(), DhGroundMeshBuild.FANNED.get(), DhGroundMeshBuild.CELLS.get() == 0 ? 0 : 100.0 * DhGroundMeshBuild.FANNED.get() / DhGroundMeshBuild.CELLS.get())
			+ (!DhGroundConfig.meshAdaptive() ? "" : String.format(Locale.ROOT, "; adaptive cells drawn by a template %d (%.1f%% of the cells built), tiles with fine samples %d of %d",
				DhGroundMeshBuild.SPLIT_CELLS.get(), DhGroundMeshBuild.CELLS.get() == 0 ? 0 : 100.0 * DhGroundMeshBuild.SPLIT_CELLS.get() / DhGroundMeshBuild.CELLS.get(), fineTiles(), HAVE.size()))
			+ (DhGroundConfig.meshTruthHeights() ? "; " + DhGroundMeshTruth.status() + "; " + DhGroundL1Feed.status() : "")
			+ String.format(Locale.ROOT, "; near backfill %s (camera %.1f blocks/s, server flight/recovery %s); %s",
				nearBackfillFrame ? "on" : "off", NEAR_BACKFILL.speed(), DhGroundFlightRadius.active(), DhGroundNearCoverage.status())
			+ DhGroundObjectClient.status() + DhGroundProxies.status() + DhGroundFrameClock.status() + DhGroundMacroLod.status();
	}

	// FM2-1b (11-25): what DhGroundMeshTruth needs of the mesh (client and render thread, but had() and firstLive(): any thread)

	/** The tile had for key k (null: none). */
	static DhGroundTile had(long k) {
		return HAVE.get(k);
	}

	/** Render thread only. Borrow immutable data already in this world's mesh; no request or disk lookup. */
	public static DhGroundTile cloudTile(ClientLevel expected, long key) {
		return expected != null && expected == level && !groundless ? had(key) : null;
	}

	/** Tile `was` replaced by `now` in HAVE if it is still the one had. */
	static boolean replaceHad(long k, DhGroundTile was, DhGroundTile now) {
		return HAVE.replace(k, was, now);
	}

	/** Tier t built again (and the finer one, whose band meets it). */
	static void truthChanged(int t) {
		changed(t);
	}

	/** Tier t built again for a morph's next light step or its end (its tiles' samples as they were: the finer tier's band unchanged). */
	static void truthStep(int t) {
		DIRTY[t] = true;
	}

	/** Tiles had that carry fine samples (adaptive cells; status). */
	private static int fineTiles() {
		int n = 0;
		for (DhGroundTile t : HAVE.values()) if (t.fine != null) n++;
		return n;
	}

	/** The loaded chunks' area about the camera now, blocks {x0, x1, z0, z1} (the client's view distance in whole chunks). */
	static double[] loadedBox() {
		Minecraft mc = Minecraft.getInstance();
		if (DhGroundFlightRadius.suspended() || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) return new double[] {1, 0, 1, 0};
		Vec3 c = mc.gameRenderer.getMainCamera().getPosition();
		int rd = DhGroundFlightRadius.effective(), cx = (int) Math.floor(c.x / 16), cz = (int) Math.floor(c.z / 16);
		return new double[] {(cx - rd) * 16.0, (cx + rd + 1) * 16.0, (cz - rd) * 16.0, (cz + rd + 1) * 16.0};
	}

	/** When tile k first went live (fade clock), null: not yet. */
	static Integer firstLive(long k) {
		return FIRST_LIVE.get(k);
	}

	/** Is tier t being built (its buffer not swapped yet)? */
	static boolean building(int t) {
		return BUILDING[t];
	}

	/** A corrected tile's colours worked out on the colour threads, handed back to DhGroundMeshTruth.RECOLOURED ({tile, texels or null, its generation}). */
	static void recolour(DhGroundTile t) {
		if (level == null) return;
		Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		int g = DhGroundMeshTruth.generation();
		colourPool().execute(() -> {
			long al = DhGroundFrameClock.threadAllocated();
			int[] px = null;
			try {
				px = DhGroundMeshColours.pixels(t, biomes, LOOKS);
			} catch (Throwable ex) {
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: a corrected tile's colours could not be worked out", ex);
			} finally {
				DhGroundFrameClock.workerAllocated(al);
				DhGroundMeshTruth.RECOLOURED.add(new Object[] {t, px, g});
			}
		});
	}

	/** Texels into tile t's block (render thread), as a tile's arrival puts them (sent with the frame's flush, meshBatchUpload). */
	static void putColours(DhGroundTile t, int[] px) {
		DhGroundMeshColours.put(t, px, low() && t.tier <= from + 2, HAVE::containsKey);
		if (!DhGroundConfig.meshBatchUpload()) DhGroundFrameClock.uploaded(DhGroundMeshColours.lastFlushBytes);
	}

	private static java.util.concurrent.ExecutorService colourPool() {
		if (colourer == null) colourer = java.util.concurrent.Executors.newFixedThreadPool(COLOUR_THREADS, r -> {
			Thread th = new Thread(r, "radaraddon-far-mesh-colour");
			th.setDaemon(true);
			th.setPriority(Thread.NORM_PRIORITY - 1);
			return th;
		});
		return colourer;
	}
}

