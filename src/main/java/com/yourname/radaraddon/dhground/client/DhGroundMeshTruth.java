package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * FM2-1b (11-25), meshTruthHeights: the true columns the server sends (L0; DhGroundTruthClient) and Distant Horizons' (L1, offer())
 * laid into the mesh's tiles so that no one sees it happen (user: "coarse first, then fine, never to the eye"):
 * <ul>
 * <li>client thread, a time budget a tick (TAKE_NS): columns taken off the queue; a finished batch put into HAVE, a tier at a time,
 * all of it or none (its tiles still the ones it was made from, the tier not being built);</li>
 * <li>its own thread: the batch laid (DhGroundMeshTruthLay: per tier, a column waits while a tile of that tier that has it is on screen
 * and still fading in; a tier already morphing takes no new batch), DhGroundTruthApply's sources best first (L0 &gt; L1 &gt; L2/L3);</li>
 * <li>a tile on screen when corrected morphs (DhGroundMeshMorph): its vertices from the old drawing to the new over the fade, by the
 * same vertex attribute and shader path as a tile's first arrival; its lights in STEPS steps (the tier built again a step at a time,
 * unchanged parts kept on the GPU); its texels in DhGroundMeshBlend steps within the frame's upload time (render thread). A tile
 * not on screen is changed as it is.</li>
 * </ul>
 * Top-level (project rule). Client thread and render thread (the same thread), its worker, the colour threads.
 */
public final class DhGroundMeshTruth {
	private DhGroundMeshTruth() {
	}

	/** Client thread time a tick for taking columns off the queue and putting batches in. */
	static final long TAKE_NS = 200_000L;
	/** Columns a batch at most; columns waiting at most (the oldest dropped past it, counted). */
	static final int BATCH = 8192, WAITING_MOST = 32768;
	/** After a morph's fade, this long more before it is let go (tenths of a second: the last light step is on screen). */
	static final int LET_GO_TENTHS = 3;

	/** Tiles morphing, by key. */
	static final ConcurrentHashMap<Long, DhGroundMeshMorph> MORPH = new ConcurrentHashMap<>();
	/** The tile instance each live buffer drew, by key (set at a tier's swap). */
	private static final java.util.concurrent.atomic.AtomicReferenceArray<Map<Long, DhGroundTile>> LIVE_BY_TIER =
		new java.util.concurrent.atomic.AtomicReferenceArray<>(DhGroundTile.TIERS);

	private static DhGroundTile liveTile(long key) {
		Map<Long, DhGroundTile> tier = LIVE_BY_TIER.get(DhGroundTile.keyTier(key));
		return tier == null ? null : tier.get(key);
	}
	private static final java.util.LinkedHashMap<DhGroundColumnKey, DhGroundMeshWait> WAITING = new java.util.LinkedHashMap<>();
	private static final ArrayDeque<DhGroundMeshLaid> TO_PUT = new ArrayDeque<>();
	private static volatile List<DhGroundMeshLaid> done;
	private static volatile boolean working;
	private static java.util.concurrent.ExecutorService worker;
	/** From the colour threads: {tile, texels}. */
	static final ConcurrentLinkedQueue<Object[]> RECOLOURED = new ConcurrentLinkedQueue<>();
	private static final List<DhGroundMeshBlend> BLENDS = new ArrayList<>();
	private static volatile int generation;
	static long taken, otherWorld, dropped, batches, laidTiers, putTiers, putBack, corrected, morphs, morphsDone, morphsLost, blends, blendSteps, plainColours, workNanos, workMost;

	/** Columns offered from elsewhere (L1), {world, Column}, taken on the client tick with the server's. */
	private static final ConcurrentLinkedQueue<Object[]> OFFERED = new ConcurrentLinkedQueue<>();
	private static final java.util.concurrent.atomic.AtomicInteger OFFERED_N = new java.util.concurrent.atomic.AtomicInteger();

	/**
	 * A column from elsewhere (L1: Distant Horizons, Column.from() L1) for world `world` (its dimension name's hash): laid exactly as
	 * the server's are (sources best first per sample). Any thread; at most WAITING_MOST waiting here (past it refused: false).
	 */
	public static boolean offer(int world, DhGroundTruthApply.Column c) {
		if (OFFERED_N.incrementAndGet() > WAITING_MOST) {
			OFFERED_N.decrementAndGet();
			return false;
		}
		OFFERED.add(new Object[] {world, c});
		return true;
	}

	/** Columns waiting here or offered and not yet taken (any thread; a plain read, near enough): DhGroundL1Feed holds back by it. */
	static int backlog() {
		return OFFERED_N.get() + WAITING.size();
	}

	private static void waitFor(DhGroundTruthApply.Column c) {
		waitFor(c, 0);
	}
	private static void waitFor(DhGroundTruthApply.Column c,int tiers) {
		// World has already been checked by take(). Never mutate a wait owned by the worker.
		var key = new DhGroundColumnKey(0, c.x(), c.z(), c.from());
		var previous = WAITING.get(key);
		if (tiers == 0) {
			tiers = DhGroundMeshWait.sampleTiers(c);
			if (tiers == 0) return;
		} else if (previous != null) {
			// put() runs after the worker finishes. An older retry must not overwrite a fresh observation.
			tiers |= previous.tiers;
			c = previous.column;
		}
		if (previous != null) {
			WAITING.put(key, new DhGroundMeshWait(c, tiers));
			return;
		}
		// (bench B 11-25, with Distant Horizons' columns coming by the thousand: the queue full, the oldest pushed out, the
		// server's true columns among them. A column of DH's does not push anything out: it is read again later)
		if (WAITING.size() >= WAITING_MOST && c.from() != DhGroundTruthApply.L0) {
			dropped++;
			return;
		}
		if (WAITING.size() >= WAITING_MOST) {
			WAITING.remove(WAITING.keySet().iterator().next());
			dropped++;
		}
		WAITING.put(key, new DhGroundMeshWait(c, tiers));
	}

	/** The client tick's part (meshTruthHeights on): batches put in, columns taken, a batch handed over, morphs moved on. */
	static void tick(int world, int top) {
		long t0 = System.nanoTime();
		try {
			put(t0, top);
			take(world, t0);
			if (!working && !WAITING.isEmpty() && TO_PUT.isEmpty()) hand(top);
			upkeep();
		} finally {
			DhGroundFrameClock.sub(DhGroundFrameClock.TRUTH, System.nanoTime() - t0);
		}
	}

	private static void take(int world, long t0) {
		Object[] c;
		int n = 0;
		while (n < BATCH && System.nanoTime() - t0 < TAKE_NS && ((c = DhGroundTruthClient.next()) != null || (c = offered()) != null)) {
			n++;
			if ((Integer) c[0] != world) {
				otherWorld++;
				continue;
			}
			taken++;
			waitFor((DhGroundTruthApply.Column) c[1]);
		}
	}

	private static Object[] offered() {
		Object[] c = OFFERED.poll();
		if (c != null) OFFERED_N.decrementAndGet();
		return c;
	}

	private static void hand(int top) {
		boolean[] tierBusy = new boolean[DhGroundTile.TIERS];
		for (DhGroundMeshMorph m : MORPH.values()) tierBusy[m.now.tier] = true;
		List<DhGroundMeshWait> waits = new ArrayList<>(Math.min(BATCH, WAITING.size()));
		for (DhGroundMeshWait w : WAITING.values()) {
			if (waits.size() >= BATCH) break;
			waits.add(w);
		}
		int g = generation, fade = fadeTenths();
		working = true;
		batches++;
		if (worker == null) worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
			Thread th = new Thread(r, "radaraddon-far-mesh-truth");
			th.setDaemon(true);
			th.setPriority(Thread.NORM_PRIORITY - 1);
			return th;
		});
		worker.execute(() -> {
			long w0 = System.nanoTime();
			List<DhGroundMeshLaid> r = null;
			try {
				r = DhGroundMeshTruthLay.lay(waits, top, tierBusy, DhGroundMesh::had, k -> fading(k, fade));
			} catch (Throwable ex) {
				RadarAddonMod.LOGGER.warn("[DhGround] FAR-MESH: true columns could not be laid in", ex);
			} finally {
				long took = System.nanoTime() - w0;
				workNanos += took;
				workMost = Math.max(workMost, took);
				done = g == generation ? (r == null ? List.of() : r) : List.of();
			}
		});
	}

	/** Is tile k on screen and still fading in (its first arrival's fade not over by LET_GO_TENTHS)? Any thread. */
	private static boolean fading(long k, int fade) {
		if (liveTile(k) == null) return false;
		Integer since = DhGroundMesh.firstLive(k);
		return since == null || age(since) < fade + LET_GO_TENTHS;
	}

	private static int age(int since) {
		return Math.floorMod(DhGroundMesh.fadeNow() - since, 32000);
	}

	private static int fadeTenths() {
		return (int) Math.ceil(DhGroundConfig.meshFadeSeconds() * 10);
	}

	/** A finished batch taken; its tiers put in while the tick's time lasts (a tier being built waits a tick). */
	private static void put(long t0, int top) {
		List<DhGroundMeshLaid> d = done;
		if (d != null) {
			done = null;
			working = false;
			TO_PUT.addAll(d);
			// (the waits handed over had their laid tiers' bits cleared there: the ones with none left go)
			WAITING.values().removeIf(w -> w.tiers == 0);
		}
		for (Iterator<DhGroundMeshLaid> it = TO_PUT.iterator(); it.hasNext() && System.nanoTime() - t0 < TAKE_NS; ) {
			DhGroundMeshLaid l = it.next();
			if (DhGroundMesh.building(l.tier)) continue;
			it.remove();
			boolean still = l.tier <= top;
			// (a tile gone live since the batch was laid may be fading in now: never morphed over its first fade)
			int fade = fadeTenths();
			for (int q = 0; q < l.keys.length && still; q++) still = DhGroundMesh.had(l.keys[q]) == l.from[q] && !fading(l.keys[q], fade);
			for (DhGroundMeshMorph m : MORPH.values()) if (m.now.tier == l.tier) still = false;
			if (!still) {
				// (its tiles changed meanwhile, or the tier is morphing: its columns wait again for that tier)
				putBack++;
				for (DhGroundTruthApply.Column c : l.columns) waitFor(c, 1 << l.tier);
				continue;
			}
			double[] box = DhGroundMesh.loadedBox();
			for (int q = 0; q < l.keys.length; q++) {
				if (!DhGroundMesh.replaceHad(l.keys[q], l.from[q], l.now[q])) continue;
				corrected++;
				DhGroundTile live = liveTile(l.keys[q]);
				if (live != null) {
					MORPH.put(l.keys[q], new DhGroundMeshMorph(live, l.now[q], box[0], box[1], box[2], box[3]));
					morphs++;
				}
				DhGroundMesh.recolour(l.now[q]);
			}
			putTiers++;
			DhGroundMesh.truthChanged(l.tier);
		}
	}

	/** Morphs moved on (client thread): a light step built when it is due, let go after the fade; one whose tile went another way dropped. */
	private static void upkeep() {
		if (MORPH.isEmpty()) return;
		int fade = fadeTenths();
		for (Iterator<Map.Entry<Long, DhGroundMeshMorph>> it = MORPH.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, DhGroundMeshMorph> e = it.next();
			DhGroundMeshMorph m = e.getValue();
			if (DhGroundMesh.had(e.getKey()) != m.now) {
				it.remove();
				morphsLost++;
				DhGroundMesh.truthChanged(m.now.tier);
				continue;
			}
			if (m.since == DhGroundMeshMorph.UNSET) continue;
			int a = age(m.since);
			int step = fade <= 0 ? DhGroundMeshMorph.STEPS : Math.min(DhGroundMeshMorph.STEPS, a * DhGroundMeshMorph.STEPS / fade);
			if (a >= fade + LET_GO_TENTHS) {
				it.remove();
				morphsDone++;
				DhGroundMesh.truthStep(m.now.tier);
			} else if (step != m.step) {
				m.step = step;
				DhGroundMesh.truthStep(m.now.tier);
			}
		}
	}

	/** The morph to draw tile t with (filling thread): its own correction's, while it lasts; null: none. */
	static DhGroundMeshMorph morph(DhGroundTile t) {
		if (MORPH.isEmpty()) return null;
		DhGroundMeshMorph m = MORPH.get(t.key());
		return m != null && m.now == t ? m : null;
	}

	/** Tier t's new buffer live (render thread): what it drew, by key; the morphs it carries start now. */
	static void swapped(int t, Map<Long, DhGroundTile> drew, int liveNow) {
		// The builder finishes this map before publishing the first part and only reads it afterwards.
		LIVE_BY_TIER.set(t, drew);
		if (MORPH.isEmpty()) return;
		for (Map.Entry<Long, DhGroundTile> e : drew.entrySet()) {
			DhGroundMeshMorph m = MORPH.get(e.getKey());
			if (m != null && m.now == e.getValue() && m.since == DhGroundMeshMorph.UNSET) m.since = liveNow;
		}
		// (bench B 11-25, with a shader pack: 7 morphs never started, their tier taking no batch from then on and the columns
		// waiting for good. A morph not yet started whose tile this tier's new buffer does not draw at all (covered by a finer
		// tier now, or out of the rings) would never start: let go, the tile is as corrected when it is next drawn)
		for (Iterator<Map.Entry<Long, DhGroundMeshMorph>> it = MORPH.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, DhGroundMeshMorph> e = it.next();
			DhGroundMeshMorph m = e.getValue();
			if (m.now.tier == t && m.since == DhGroundMeshMorph.UNSET && !drew.containsKey(e.getKey())) {
				it.remove();
				morphsLost++;
			}
		}
	}

	/**
	 * One step of the corrected tiles' colours (render thread, within the frame's upload time): a worked-out tile's texels put
	 * in (one not on screen as they are; one on screen from its old texels, a blend), or the next due step of a blend. False:
	 * nothing to do now.
	 */
	static boolean colourStep() {
		long t0 = System.nanoTime();
		try {
			return colourStep0();
		} finally {
			DhGroundFrameClock.sub(DhGroundFrameClock.TRUTH_TEX, System.nanoTime() - t0);
		}
	}

	private static boolean colourStep0() {
		Object[] r;
		int scan=0;
		while (scan++ < 64 && (r = RECOLOURED.poll()) != null) {
			DhGroundTile t = (DhGroundTile) r[0];
			int[] px = (int[]) r[1];
			if ((Integer) r[2] != generation || px == null || DhGroundMesh.had(t.key()) != t) continue;
			int[] old = liveTile(t.key()) != null ? DhGroundMeshColours.read(t) : null;
			BLENDS.removeIf(b -> b.tile.key() == t.key());
			if (old == null) {
				plainColours++;
				DhGroundMesh.putColours(t, px);
				return true;
			}
			if (java.util.Arrays.equals(old, px)) continue;
			BLENDS.add(new DhGroundMeshBlend(t, old, px, System.nanoTime(), DhGroundMeshBlend.steps(old, px)));
			blends++;
			// (its first step now)
			break;
		}
		long now = System.nanoTime(), fadeNs = (long) (DhGroundConfig.meshFadeSeconds() * 1e9);
		for (Iterator<DhGroundMeshBlend> it = BLENDS.iterator(); it.hasNext(); ) {
			DhGroundMeshBlend b = it.next();
			if (DhGroundMesh.had(b.tile.key()) != b.tile) {
				it.remove();
				continue;
			}
			int due = fadeNs <= 0 ? b.steps : (int) Math.min(b.steps, 1 + (now - b.start) * b.steps / fadeNs);
			if (due <= b.done) continue;
			b.done = due;
			DhGroundMesh.putColours(b.tile, DhGroundMeshBlend.at(b.from, b.to, due, b.steps));
			blendSteps++;
			if (b.done >= b.steps) it.remove();
			return true;
		}
		return false;
	}

	/** Leaving the world, or the mesh started again. */
	static void forget() {
		generation++;
		MORPH.clear();
		for (int tier = 0; tier < LIVE_BY_TIER.length(); tier++) LIVE_BY_TIER.set(tier, null);
		WAITING.clear();
		TO_PUT.clear();
		RECOLOURED.clear();
		BLENDS.clear();
		OFFERED.clear();
		OFFERED_N.set(0);
		DhGroundTruthClient.clear();
	}

	static int generation() {
		return generation;
	}

	static String status() {
		return String.format(Locale.ROOT, "true columns: taken %d (other world %d), waiting %d (dropped %d), batches %d (%.2f ms mean, %.2f most), tiers put %d (put back %d), tiles corrected %d, morphs %d now %d done %d lost %d, colour blends %d (%d steps, %d put as they were)",
			taken, otherWorld, WAITING.size(), dropped + DhGroundTruthClient.droppedOver, batches, batches == 0 ? 0 : workNanos / 1e6 / batches, workMost / 1e6, putTiers, putBack, corrected, morphs, MORPH.size(), morphsDone, morphsLost, blends, blendSteps, plainColours);
	}
}
