package com.yourname.radaraddon.dhground;

import java.util.*;

/**
 * FAR-MESH throughput bench (offline, no game): the mesh client's rings and asks (DhGroundRings, DhGroundCover, as they are),
 * the network's packet limits, and the server's allowance, kept-for-later queue and tile threads, with a camera flying a
 * straight line. Server "old" is a replica of DhGroundServer.asked/onServerTick before feat/farmesh-srv-throughput; "new"
 * runs DhGroundQueue (the class the server now uses) as it is.
 * <p>
 * Out: within 1 km, tiers coarser than wanted (the client's near(): average, p95, at most, after the warm-up), places with no
 * tile at all, kept too long a minute, late answers dropped a minute, tiles worked out a second and how many of them never
 * reached the screen.
 */
public final class FlowSim {
	static final long TICK = 50_000_000L;
	// parameters
	double speed = 60, height = 4, costMs = 3.1, liveMs = 500, heading = 0.35;
	/** A tier's own cost a tile (ms; 0 or none: costMs), "tierCost=0:55,1:15" (grid study 11-25: a finer or adaptive tier). */
	double[] tierCost;
	int perSecond = 400, threads = 8, seconds = 240, warm = 60, cells = 48, km = 64;
	boolean newServer;

	// client state (DhGroundMesh)
	final Map<Long, Long> had = new HashMap<>(); // key -> when it came
	final Map<Long, Long> askedAt = new HashMap<>();
	Set<Long> wanted = new HashSet<>(), split = new HashSet<>(), drawn = new HashSet<>();
	long[] order = new long[0];
	int from, top;
	double wayX, wayZ, lastX = Double.NaN, lastZ;
	long lastAt;
	// network
	final ArrayDeque<long[]> toServer = new ArrayDeque<>();
	final ArrayDeque<Long> toClient = new ArrayDeque<>();
	// metrics
	double nearSum;
	long nearN, holeLooks, holeN;
	double nearMost;
	final List<Double> nearAll = new ArrayList<>();
	long lateDropped, asked, answered, accepted;
	final Set<Long> everLive = new HashSet<>();

	// server: tile threads (a job: key, submitted; FIFO in "old", priority in "new")
	final Map<Long, Long> made = new HashMap<>(); // key -> done at (Long.MAX: being made)
	double[] free;
	long withdrawnWanted, startWarmStale;
	long workedOut, stale, keptForLater, overBudget, skippedGone, workedAfterWarm, startWarmWorked;
	final Set<Long> madeKeys = new HashSet<>();

	// ---- old server (replica) ----
	final OldAsker asker = new OldAsker();

	/** DhGroundAsker's kept-for-later line as it was before this branch (DH-B2-P2), for the "old" server. */
	static final class OldAsker {
		final DhGroundBudget budget = new DhGroundBudget();
		final ArrayDeque<Long> later = new ArrayDeque<>();
		final HashMap<Long, Long> laterKeys = new HashMap<>();
		static final int LATER_MOST = 1024;
		static final long LATER_LONGEST = 3_000_000_000L;

		boolean later(long key, boolean front, long now) {
			if (laterKeys.containsKey(key)) return true;
			if (laterKeys.size() >= LATER_MOST) return false;
			laterKeys.put(key, now);
			if (front) later.addFirst(key);
			else later.addLast(key);
			return true;
		}

		long[] next(int n, long now, long[] stale) {
			long[] out = new long[n];
			int k = 0;
			while (k < n && !later.isEmpty()) {
				long key = later.pollFirst();
				Long since = laterKeys.remove(key);
				if (since != null && now - since > LATER_LONGEST) {
					stale[0]++;
					continue;
				}
				out[k++] = key;
			}
			return Arrays.copyOf(out, k);
		}
	}
	final ArrayDeque<long[]> fifo = new ArrayDeque<>(); // {key, submitted}
	int waitingEach;
	final List<long[]> running = new ArrayList<>(); // {key, done}
	final Map<Long, Long> laterSince = new HashMap<>();
	final long[] staleLater = new long[1];

	// ---- new server ----
	DhGroundQueue queue;

	/** straight; zigzag (a 90 degree turn every 20 s, left and right in turn); circle (a turn of 3 degrees a second). */
	String path = "straight";
	/** dump=file: the tiles in the order the tile threads took them ("tier x z" a line), for the real-game bench to replay. */
	StringBuilder dump;
	String dumpTo;
	/** level: `height` throughout; dive: from `height` to 400 over the sea and back, a 60 s period (the finest tiers come and go). */
	String climb = "level";
	double px, pz;
	long pathAt;

	/** The camera moved on to time t (called once a tick, in order). */
	void move(long t) {
		double dt = (t - pathAt) / 1e9;
		pathAt = t;
		double s = t / 1e9, h = heading;
		if (path.equals("zigzag")) h += ((int) (s / 20) % 2 == 0 ? 0 : Math.PI / 2);
		else if (path.equals("circle")) h += Math.toRadians(3) * s;
		px += Math.cos(h) * speed * dt;
		pz += Math.sin(h) * speed * dt;
	}

	double heightAt(long t) {
		if (!climb.equals("dive")) return height;
		double s = t / 1e9;
		return height + (400 - height) * (0.5 - 0.5 * Math.cos(2 * Math.PI * s / 60));
	}

	void run() {
		free = new double[threads];
		if (newServer) {
			queue = new DhGroundQueue();
			queue.perSecond = queue.first = perSecond;
			queue.onWithdraw = k -> {
				if (wanted.contains(k) || split.contains(k)) withdrawnWanted++;
			};
		}
		long end = seconds * 1_000_000_000L;
		int tick = 0;
		for (long now = 0; now < end; now += TICK, tick++) {
			move(now);
			double cx = px, cz = pz, cy = heightAt(now);
			// client: answers of the last tick
			while (!toClient.isEmpty()) accept(toClient.poll(), now);
			if (tick % 10 == 0) rings(cx, cz, cy, now);
			if (tick % 2 == 0) ask(cx, cz, cy, now);
			if (tick % 2 == 0) cover(now);
			// server
			while (!toServer.isEmpty()) {
				long[] a = toServer.poll();
				if (newServer) newAsked(a, cx, cz, now);
				else oldAsked(a, now, false);
			}
			pool(now);
			serverTick(cx, cz, now);
			if (now == warm * 1_000_000_000L) {
				startWarmWorked = workedOut;
				startWarmStale = staleLater[0];
			}
		}
	}

	// ---------------- client ----------------
	void rings(double cx, double cz, double cy, long now) {
		double h = Math.max(1, cy);
		from = 0;
		while (from < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(from) * cells < 2 * h) from++;
		top = from;
		while (top < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(top) * cells < km * 1000.0) top++;
		double[] all = DhGroundRings.radii(top + 1, from, cells);
		long[] keys = DhGroundRings.tiers(cx, cz, all);
		Set<Long> nw = new HashSet<>(keys.length * 2);
		for (long k : keys) nw.add(k);
		Set<Long> above = new HashSet<>();
		for (long k : keys) for (long p = DhGroundTile.parent(k); p != DhGroundTile.NONE_KEY && DhGroundTile.keyTier(p) <= top && above.add(p); p = DhGroundTile.parent(p)) {
		}
		had.keySet().removeIf(k -> !nw.contains(k) && !above.contains(k) && !drawn.contains(k));
		askedAt.keySet().removeIf(k -> !nw.contains(k) && !above.contains(k));
		wanted = nw;
		split = above;
		if (!Double.isNaN(lastX)) {
			double dt = (now - lastAt) / 1e9, dx = cx - lastX, dz = cz - lastZ;
			wayX = 0.5 * wayX + 0.5 * dx / dt;
			wayZ = 0.5 * wayZ + 0.5 * dz / dt;
		}
		lastX = cx;
		lastZ = cz;
		lastAt = now;
		double sp = Math.hypot(wayX, wayZ), reach = all[Math.min(top, from + 2)];
		double lead = sp < 1 ? 0 : Math.min(3.0, reach / sp);
		order = DhGroundCover.byWay(keys, cx, cz, wayX, wayZ, lead, from + 1);
		if (now >= warm * 1_000_000_000L) near(cx, cz);
	}

	void ask(double cx, double cz, double cy, long now) {
		int owed = 0;
		for (Long since : askedAt.values()) if (now - since < 4_000_000_000L) owed++;
		if (owed >= 256) return;
		long[] next = DhGroundCover.askOrder(order, wanted, split, had::containsKey, k -> {
			Long since = askedAt.get(k);
			return since != null && now - since < 4_000_000_000L;
		}, top, Math.min(48, 256 - owed));
		if (next.length == 0) return;
		for (long k : next) askedAt.put(k, now);
		asked += next.length;
		long[] pkt = new long[next.length + 5];
		System.arraycopy(next, 0, pkt, 5, next.length);
		pkt[0] = Double.doubleToLongBits(cx);
		pkt[1] = Double.doubleToLongBits(cy);
		pkt[2] = Double.doubleToLongBits(cz);
		pkt[3] = Double.doubleToLongBits(wayX);
		pkt[4] = Double.doubleToLongBits(wayZ);
		toServer.add(pkt);
	}

	void accept(long key, long now) {
		answered++;
		askedAt.remove(key);
		if (!wanted.contains(key) && !split.contains(key)) {
			if (now >= warm * 1_000_000_000L) lateDropped++;
			return;
		}
		accepted++;
		had.put(key, now);
	}

	boolean live(long k, long now) {
		Long c = had.get(k);
		return c != null && now - c >= liveMs * 1_000_000L;
	}

	void cover(long now) {
		drawn = DhGroundCover.drawn(wanted, split, had::containsKey, drawn, k -> live(k, now), top);
		for (long k : drawn) if (live(k, now)) everLive.add(k);
	}

	void near(double cx, double cz) {
		long now = lastAt;
		double sum = 0;
		int n = 0, holes = 0, all = 0;
		for (long k : wanted) {
			int t = DhGroundTile.keyTier(k);
			if (Math.max(Math.abs(DhGroundTile.centre(t, DhGroundTile.keyX(k)) - cx), Math.abs(DhGroundTile.centre(t, DhGroundTile.keyZ(k)) - cz)) > 1000) continue;
			all++;
			int up = -1;
			for (long p = k; p != DhGroundTile.NONE_KEY; p = DhGroundTile.parent(p)) if (drawn.contains(p) && live(p, now)) {
				up = DhGroundTile.keyTier(p) - t;
				break;
			}
			if (up < 0 && !drawn.contains(k)) for (int c = 0; c < 4 && t > 0; c++) if (drawn.contains(DhGroundTile.child(k, c)) && live(DhGroundTile.child(k, c), now)) up = 0;
			if (up < 0) {
				holes++;
				continue;
			}
			sum += up;
			n++;
		}
		holeLooks += all;
		holeN += holes;
		if (n == 0) return;
		double v = sum / n;
		nearSum += v;
		nearN++;
		nearAll.add(v);
		nearMost = Math.max(nearMost, v);
	}

	// ---------------- tile threads ----------------
	/** Jobs started while a thread is free within this tick; the next job comes from the FIFO (old) or the queue (new). */
	void pool(long now) {
		long tickEnd = now + TICK;
		// finished ones
		for (Iterator<long[]> it = running.iterator(); it.hasNext(); ) {
			long[] r = it.next();
			if (r[1] <= now) {
				it.remove();
				done(r[0], r[1]);
			}
		}
		while (true) {
			int th = 0;
			for (int i = 1; i < threads; i++) if (free[i] < free[th]) th = i;
			double start = Math.max(free[th], now);
			if (start >= tickEnd) break;
			long key;
			if (newServer) {
				key = queue.take((long) start);
				if (key == DhGroundQueue.NONE) break;
			} else {
				long[] j = fifo.poll();
				if (j == null) break;
				key = j[0];
			}
			if (newServer) made.put(key, Long.MAX_VALUE);
			int tier = DhGroundTile.keyTier(key);
			double cost = (tierCost != null && tier < tierCost.length && tierCost[tier] > 0 ? tierCost[tier] : costMs) * 1e6;
			free[th] = start + cost;
			workedOut++;
			madeKeys.add(key);
			if (dump != null) dump.append(DhGroundTile.keyTier(key)).append(' ').append(DhGroundTile.keyX(key)).append(' ').append(DhGroundTile.keyZ(key)).append('\n');
			running.add(new long[] {key, (long) (start + cost)});
		}
		for (int i = 0; i < threads; i++) if (free[i] < now) free[i] = now;
	}

	void done(long key, long at) {
		made.put(key, at);
		if (!newServer) {
			waitingEach--;
			Integer n = listeners.remove(key);
			for (int i = 0; i < (n == null ? 0 : n); i++) ready.add(key);
			return;
		}
		ready.add(key);
	}

	final ArrayDeque<Long> ready = new ArrayDeque<>();
	final Map<Long, Integer> listeners = new HashMap<>();

	void serverTick(double cx, double cz, long now) {
		if (newServer) {
			queue.tick(now);
			// (what is still wanted and made: straight to the ready list)
		} else {
			if (!asker.later.isEmpty()) {
				laterSince.clear();
				for (Long key : asker.later) {
					if (laterSince.size() >= 32) break;
					laterSince.put(key, asker.laterKeys.getOrDefault(key, now));
				}
				long[] keys = asker.next(32, now, staleLater);
				if (keys.length > 0) oldAsked(keys, now, true);
			}
		}
		// four packets of 8 a tick
		for (int i = 0; i < 32 && !ready.isEmpty(); i++) toClient.add(ready.poll());
	}

	// ---------------- old server: DhGroundServer.asked as it was ----------------
	static final int WAITING_EACH = 640;

	void oldAsked(long[] pkt, long now, boolean again) {
		long[] tiles = again ? pkt : Arrays.copyOfRange(pkt, 5, pkt.length);
		int first = perSecond;
		for (int k = 0; k < tiles.length; k++) {
			long key = tiles[k];
			if (!again && asker.laterKeys.containsKey(key)) continue;
			if (waitingEach >= WAITING_EACH || !asker.budget.take(now, perSecond, first)) {
				if (again) {
					for (int j = tiles.length - 1; j >= k; j--) asker.later(tiles[j], true, laterSince.getOrDefault(tiles[j], now));
					return;
				}
				if (asker.later(key, false, now)) keptForLater++;
				else overBudget++;
				continue;
			}
			Long m = made.get(key);
			if (m != null && m != Long.MAX_VALUE) {
				ready.add(key);
				continue;
			}
			if (m == null) {
				if (made.size() > DhGroundWorld.TILES_KEPT) made.values().removeIf(v -> v != Long.MAX_VALUE);
				made.put(key, Long.MAX_VALUE);
				fifo.add(new long[] {key, now});
				waitingEach++;
			}
			// (being made, or just put to be made: one more answer to this asker when done, as whenComplete did)
			listeners.merge(key, 1, Integer::sum);
		}
	}

	// ---------------- new server: DhGroundQueue ----------------
	void newAsked(long[] pkt, double sx, double sz, long now) {
		double cx = Double.longBitsToDouble(pkt[0]), cz = Double.longBitsToDouble(pkt[2]);
		double vx = Double.longBitsToDouble(pkt[3]), vz = Double.longBitsToDouble(pkt[4]);
		long[] tiles = Arrays.copyOfRange(pkt, 5, pkt.length);
		queue.camera(cx, cz, vx, vz, now);
		for (long key : tiles) {
			Long m = made.get(key);
			if (m != null && m != Long.MAX_VALUE) {
				ready.add(key);
				continue;
			}
			// (being made: its answer goes out when done)
			if (m != null) continue;
			if (made.size() > DhGroundWorld.TILES_KEPT) made.values().removeIf(v -> v != Long.MAX_VALUE);
			queue.ask(key, now);
		}
	}

	// ---------------- report ----------------
	String report() {
		Collections.sort(nearAll);
		double p95 = nearAll.isEmpty() ? 0 : nearAll.get((int) Math.min(nearAll.size() - 1, Math.floor(nearAll.size() * 0.95)));
		double minutes = (seconds - warm) / 60.0, after = (workedOut - startWarmWorked) / (double) (seconds - warm);
		long wasted = 0;
		for (long k : madeKeys) if (!everLive.contains(k)) wasted++;
		long st = newServer ? queue.stale : staleLater[0] - startWarmStale;
		return String.format(Locale.ROOT, "near %.2f p95 %.2f most %.2f holes %.1f%% stale/min %.1f lateDropped/min %.1f worked/s %.1f wasted %.0f%% keptForLater %d overBudget %d%s",
			nearN == 0 ? -1 : nearSum / nearN, p95, nearMost, holeLooks == 0 ? 0 : 100.0 * holeN / holeLooks, st / minutes, lateDropped / minutes, after,
			madeKeys.isEmpty() ? 0 : 100.0 * wasted / madeKeys.size(), newServer ? queue.kept : keptForLater, newServer ? queue.overflow : overBudget,
			newServer ? String.format(Locale.ROOT, " withdrawn %d (still wanted %d)", queue.withdrawn, withdrawnWanted) : "");
	}

	public static void main(String[] a) {
		FlowSim s = new FlowSim();
		for (String kv : a) {
			String[] p = kv.split("=");
			switch (p[0]) {
				case "speed" -> s.speed = Double.parseDouble(p[1]);
				case "height" -> s.height = Double.parseDouble(p[1]);
				case "cost" -> s.costMs = Double.parseDouble(p[1]);
				case "live" -> s.liveMs = Double.parseDouble(p[1]);
				case "rate" -> s.perSecond = Integer.parseInt(p[1]);
				case "threads" -> s.threads = Integer.parseInt(p[1]);
				case "seconds" -> s.seconds = Integer.parseInt(p[1]);
				case "warm" -> s.warm = Integer.parseInt(p[1]);
				case "server" -> s.newServer = p[1].equals("new");
				case "path" -> s.path = p[1];
				case "dump" -> {
					s.dumpTo = p[1];
					s.dump = new StringBuilder();
				}
				case "climb" -> s.climb = p[1];
				case "cells" -> s.cells = Integer.parseInt(p[1]);
				case "tierCost" -> {
					s.tierCost = new double[DhGroundTile.TIERS];
					for (String tc : p[1].split(",")) s.tierCost[Integer.parseInt(tc.split(":")[0])] = Double.parseDouble(tc.split(":")[1]);
				}
				default -> throw new IllegalArgumentException(kv);
			}
		}
		s.run();
		System.out.println(s.report());
		if (s.dumpTo != null) try {
			java.nio.file.Files.writeString(java.nio.file.Path.of(s.dumpTo), s.dump);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}
}
