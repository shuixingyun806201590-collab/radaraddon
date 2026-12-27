package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Random;

/** No game classes. Replay vanilla tick de-duplication and TAOV chunk traversal. */
public final class GiantRemovalChecksTest {
	private static final Object EAST = new Object();
	private static int checks;

	private static void expect(boolean value) {
		if (!value) throw new AssertionError("check " + checks);
		checks++;
	}

	private static long root(int x, int y, int z) {
		return ((long)x & 0x3ffffffL) << 38 | ((long)z & 0x3ffffffL) << 12 | (y & 4095L);
	}

	private record Cell(int x, int y, int z, int group, int part, GiantKind kind) {}

	private static void part(ArrayList<Cell> cells, GiantKind kind, int group, int x, int y, int z) {
		for (int i = 0; i < kind.parts(); i++) {
			cells.add(new Cell(x + kind.a(i), y + kind.b(i), z + kind.c(i), group, i, kind));
		}
	}

	// Ground blueprint n1000.nbt. Each side has two 36-cell ends and ten 16+8-cell stations.
	private static long replay(int dx, int dz) {
		var cells = new ArrayList<Cell>();
		int groups = 0;
		for (int z : new int[]{dz + 1, dz + 15}) {
			part(cells, GiantKind.SPROCKET, groups++, dx, 1, z);
			for (int x = dx + 3; x <= dx + 21; x += 2) {
				part(cells, GiantKind.ROAD, groups++, x, 0, z);
				part(cells, GiantKind.SUSP, groups++, x, 2, z);
			}
			part(cells, GiantKind.IDLER, groups++, dx + 23, 1, z);
		}
		expect(groups == 44 && cells.size() == 624);
		long[] roots = new long[groups], live = new long[groups], scheduled = new long[groups];
		for (var cell : cells) {
			if (cell.part == 0) roots[cell.group] = root(cell.x, cell.y, cell.z);
			live[cell.group] |= 1L << cell.part;
		}
		cells.sort(Comparator.comparingInt((Cell c) -> c.x >> 4).thenComparingInt(c -> c.z >> 4)
			.thenComparingInt(Cell::x).thenComparingInt(Cell::y).thenComparingInt(Cell::z));
		GiantRemovalChecks batch = GiantRemovalChecks.current(cells, 123);
		int baseline = 0, attempts = 0, reads = 0, added = 0;
		for (var cell : cells) {
			int g = cell.group;
			int n = cell.kind.parts();
			long all = GiantRemovalChecks.siblings(n, cell.part);
			int oldCount = Long.bitCount(live[g]);
			live[g] &= ~(1L << cell.part);
			baseline += n - 1;
			attempts += oldCount - 1;
			long todo = all & ~batch.covered(roots[g], cell.kind, EAST);
			reads += Long.bitCount(todo);
			long newChecks = todo & live[g] & ~scheduled[g];
			if (newChecks != 0) batch.mark(roots[g], cell.kind, EAST, newChecks);
			added += Long.bitCount(newChecks);
			expect((scheduled[g] | newChecks) == (scheduled[g] | live[g]));
			scheduled[g] |= newChecks;
		}
		expect(baseline == 10960 && attempts == 5480 && added == 580);
		expect(reads < baseline / 5);
		return reads;
	}

	public static void main(String[] args) {
		Object level = new Object();
		Object other = new Object();
		var batch = GiantRemovalChecks.current(level, 5);
		batch.mark(23L, GiantKind.SPROCKET, EAST, 1L << 35);
		batch.mark(23L, GiantKind.SPROCKET, EAST, 1);
		expect(batch.covered(23L, GiantKind.SPROCKET, EAST) == (1L << 35 | 1));
		expect(batch.covered(23L, GiantKind.SPROCKET, other) == 0);
		expect(batch.covered(23L, GiantKind.IDLER, EAST) == 0);
		expect(batch.covered(23L, GiantKind.SPROCKET, EAST) != 0);
		expect(GiantRemovalChecks.current(level, 6).covered(23L, GiantKind.SPROCKET, EAST) == 0);
		batch.mark(23L, GiantKind.SPROCKET, EAST, -1L);
		expect(GiantRemovalChecks.current(other, 6).covered(23L, GiantKind.SPROCKET, EAST) == 0);
		for (int i = 0; i < 512; i++) batch.mark(i, GiantKind.IDLER, EAST, i);
		for (int i = 0; i < 512; i++) {
			long value = batch.covered(i, GiantKind.IDLER, EAST);
			expect(value == 0 || value == i);
		}

		// Random removals interleaved with unloaded sections, earlier ticks and partial same-tick restoration.
		Random rng = new Random(108);
		for (GiantKind k : GiantKind.values()) {
			long full = (1L << k.parts()) - 1;
			for (int t = 0; t < 100; t++) {
				batch = GiantRemovalChecks.current(level, t);
				long pending = rng.nextLong() & full;
				for (int j = 0; j < 100; j++) {
					long siblings = GiantRemovalChecks.siblings(k.parts(), rng.nextInt(k.parts()));
					expect(Long.bitCount(siblings) == k.parts() - 1 && (siblings & ~full) == 0);
					long visible = rng.nextLong() & siblings;
					long covered = batch.covered(0, k, EAST);
					long fresh = visible & ~covered & ~pending;
					expect((fresh | pending) == (visible | pending));
					if (fresh != 0) batch.mark(0, k, EAST, fresh);
					pending = fresh | (pending & (covered | rng.nextLong()));
				}
			}
		}

		long worst = 0, best = Long.MAX_VALUE;
		for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
			long reads = replay(-28672000 + x, 12288000 + z);
			best = Math.min(best, reads);
			worst = Math.max(worst, reads);
		}
		System.out.printf("%d checks, 256 N1000 placements, probes 10960 -> %d..%d, requests 5480 -> 580%n",
			checks, best, worst);
	}
}
