package com.yourname.radaraddon.destruction;

import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.world.phys.Vec3;

/**
 * BLAST-3: EW-08 F1 ({@link DestructionJob#heldBack}) answered from a 32-block grid of the queued blasts instead of a walk over the
 * whole queue on every call (spark w3zWH1LOrx: heldBack was 58 % of the service's time). Same answer on the same queue: every queued
 * non-contact job is listed where its box is (DestructionJob.holds checks due time, overlap, start and arrival order live), listed
 * again when its centre moves (a cook-off prepared on its ship) and taken out when it leaves the queue.
 */
final class DestructionHoldIndex {
	private static final int SHIFT = 5;
	private final HashMap<Long, ArrayList<DestructionJob>> grid = new HashMap<>();

	void add(DestructionJob x) {
		remove(x); // after clear() its old keys find nothing, or other jobs' lists where it is not
		if (x.contact) return;
		double r = x.request.profile().radius();
		Vec3 c = x.request.center();
		int x0 = cell(c.x - r), x1 = cell(c.x + r), y0 = cell(c.y - r), y1 = cell(c.y + r), z0 = cell(c.z - r), z1 = cell(c.z + r);
		long[] keys = new long[(x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1)];
		int i = 0;
		for (int gx = x0; gx <= x1; gx++)
			for (int gy = y0; gy <= y1; gy++)
				for (int gz = z0; gz <= z1; gz++) {
					long key = key(gx, gy, gz);
					grid.computeIfAbsent(key, k -> new ArrayList<>(4)).add(x);
					keys[i++] = key;
				}
		x.gridKeys = keys;
	}

	void remove(DestructionJob x) {
		long[] keys = x.gridKeys;
		if (keys == null) return;
		x.gridKeys = null;
		for (long key : keys) {
			ArrayList<DestructionJob> list = grid.get(key);
			if (list == null) continue;
			list.remove(x);
			if (list.isEmpty()) grid.remove(key);
		}
	}

	/** DestructionJob.heldBack(queue, job, now) for the queue this index lists. */
	boolean held(DestructionJob job, long now) {
		return holder(job, now) != null;
	}

	/** A queued job that holds {@code job} back (F1), or null. */
	DestructionJob holder(DestructionJob job, long now) {
		if (job.contact || job.started()) return null;
		double r = job.request.profile().radius();
		Vec3 c = job.request.center();
		int x0 = cell(c.x - r), x1 = cell(c.x + r), y0 = cell(c.y - r), y1 = cell(c.y + r), z0 = cell(c.z - r), z1 = cell(c.z + r);
		for (int gx = x0; gx <= x1; gx++)
			for (int gy = y0; gy <= y1; gy++)
				for (int gz = z0; gz <= z1; gz++) {
					ArrayList<DestructionJob> list = grid.get(key(gx, gy, gz));
					if (list == null) continue;
					for (int i = 0, n = list.size(); i < n; i++) if (DestructionJob.holds(list.get(i), job, now)) return list.get(i);
				}
		return null;
	}

	void clear() {
		grid.clear();
	}

	int cells() {
		return grid.size();
	}

	private static int cell(double v) {
		return ((int) Math.floor(v)) >> SHIFT;
	}

	private static long key(int x, int y, int z) {
		return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
	}
}
