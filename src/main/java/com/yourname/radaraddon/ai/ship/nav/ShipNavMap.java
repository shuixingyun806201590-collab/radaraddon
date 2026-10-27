package com.yourname.radaraddon.ai.ship.nav;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * The shared coarse sea chart of one world (card section 3.2): a lazily filled grid of {@code cell} m cells (8 m by default: a hull's
 * half-width is a few cells, a 120 m channel is 15) grouped in 16 x 16 blocks (128 m, 256 terrain queries, half a tick's default
 * budget). Each cell holds one {@link ShipDepthSource#floorY} sample at its centre; per draft {@link ShipNavLayer} the map derives a
 * clearance field: the exact Euclidean distance from a cell centre to the nearest non navigable sample (land, shallow, unknown or not yet
 * sampled), computed block by block with a two pass distance transform over a halo of {@link #CAP_CELLS} cells and cached until a
 * block in that halo is (re)sampled.
 * <p>Conservative by construction: unknown is blocked, and clearance is only reported once every block within the asked reach is
 * complete; a world point's clearance is the cell's minus {@link #pointMargin} (the point may be off centre and the real shore lies
 * somewhere between the last deep sample and the first blocked one).
 * <p>Sampling runs only inside {@link #service(ShipNavBudget)}, in request order (FIFO, one block at a time), stopping when the tick's
 * terrain budget is spent; requests come from the planner (around the nodes it expands), the follower / guard (along the predicted
 * track) and the formation. Blocks are re-sampled after {@code refreshTicks} (players build; 5 min) and blocks with unknown cells after
 * {@code unknownRetryTicks} (chunks load; 10 s); the old data stays in use until the new pass completes.
 */
public final class ShipNavMap {
	public static final int BLOCK = 16, BLOCK_SHIFT = 4, BLOCK_MASK = 15;
	/** Halo of the distance transform: clearances above this many cells read as the cap (256 m at 8 m cells, enough for a six ship wedge). */
	public static final int CAP_CELLS = 32;
	private static final int W = BLOCK + 2 * CAP_CELLS;

	public final double cell, seaLevel;
	/** Taken off a cell's clearance for a world point (1.25 cells): off-centre point plus the shore lying short of the first blocked sample. */
	public double pointMargin;
	public int refreshTicks = 20 * 300, unknownRetryTicks = 20 * 10;
	final ShipDepthSource source;
	private final HashMap<Long, ShipNavBlock> blocks = new HashMap<Long, ShipNavBlock>();
	private final ArrayList<ShipNavBlock> queue = new ArrayList<ShipNavBlock>();
	private int head;
	private final ArrayList<ShipNavLayer> layers = new ArrayList<ShipNavLayer>();
	private final boolean[] blockedScratch = new boolean[W * W];
	private final int[] gScratch = new int[W * W];
	private ShipNavBlock last;
	long now;
	public long sampledBlocks, transforms;

	public ShipNavMap(ShipDepthSource source, double seaLevel, double cell) {
		this.source = source;
		this.seaLevel = seaLevel;
		this.cell = cell;
		this.pointMargin = cell * 1.25;
	}

	public ShipNavMap(ShipDepthSource source, double seaLevel) {
		this(source, seaLevel, 8.0);
	}

	static long key(int bx, int bz) {
		return ((long) bx << 32) ^ (bz & 0xffffffffL);
	}

	public int cellOf(double w) {
		return (int) Math.floor(w / cell);
	}

	public double centre(int c) {
		return (c + 0.5) * cell;
	}

	public double capMetres() {
		return CAP_CELLS * cell;
	}

	/** The layer for a draft (rounded to 0.5 m), created on first use. */
	public ShipNavLayer layer(double draft) {
		double d = Math.round(draft * 2.0) / 2.0;
		for (int i = 0; i < layers.size(); i++) if (layers.get(i).draft == d) return layers.get(i);
		ShipNavLayer l = new ShipNavLayer(this, layers.size(), d);
		layers.add(l);
		return l;
	}

	private ShipNavBlock peek(int bx, int bz) {
		ShipNavBlock l = last;
		if (l != null && l.bx == bx && l.bz == bz) return l;
		ShipNavBlock b = blocks.get(Long.valueOf(key(bx, bz)));
		if (b != null) last = b;
		return b;
	}

	private ShipNavBlock get(int bx, int bz) {
		ShipNavBlock b = peek(bx, bz);
		if (b == null) {
			b = new ShipNavBlock(bx, bz);
			blocks.put(Long.valueOf(b.key), b);
			last = b;
		}
		return b;
	}

	private void enqueue(ShipNavBlock b) {
		if (b.queued) return;
		b.queued = true;
		b.sampled = 0;
		queue.add(b);
	}

	/** Queues the block of cell (cx, cz) for sampling (or refresh) if needed; true when it is complete and current. */
	public boolean request(int cx, int cz) {
		ShipNavBlock b = get(cx >> BLOCK_SHIFT, cz >> BLOCK_SHIFT);
		return touch(b);
	}

	private boolean touch(ShipNavBlock b) {
		if (!b.complete) {
			enqueue(b);
			return false;
		}
		if (!b.queued) {
			long age = now - b.sampledTick;
			if (age >= refreshTicks || (b.unknown > 0 && age >= unknownRetryTicks)) enqueue(b);
		}
		return true;
	}

	/** True when every block within reach cells of (cx, cz) is complete; queues the missing ones. */
	public boolean ready(int cx, int cz, int reach) {
		boolean ok = true;
		int bx0 = (cx - reach) >> BLOCK_SHIFT, bx1 = (cx + reach) >> BLOCK_SHIFT, bz0 = (cz - reach) >> BLOCK_SHIFT, bz1 = (cz + reach) >> BLOCK_SHIFT;
		for (int bx = bx0; bx <= bx1; bx++)
			for (int bz = bz0; bz <= bz1; bz++)
				if (!touch(get(bx, bz))) ok = false;
		return ok;
	}

	/** Spends the tick's remaining terrain budget on the sampling queue. Call before reading; the planner and follower do. */
	public void service(ShipNavBudget budget) {
		now = budget.tick;
		while (head < queue.size() && budget.terrainLeft()) {
			ShipNavBlock b = queue.get(head);
			while (b.sampled < ShipNavBlock.SIZE && budget.terrainLeft()) {
				int i = b.sampled;
				int cx = (b.bx << BLOCK_SHIFT) | (i >> BLOCK_SHIFT), cz = (b.bz << BLOCK_SHIFT) | (i & BLOCK_MASK);
				double wx = centre(cx), wz = centre(cz);
				budget.terrain();
				b.floor[i] = (float) source.floorY((int) Math.floor(wx), (int) Math.floor(wz));
				b.sampled++;
			}
			if (b.sampled < ShipNavBlock.SIZE) break;
			finish(b);
			head++;
		}
		if (head > 256) {
			queue.subList(0, head).clear();
			head = 0;
		}
	}

	private void finish(ShipNavBlock b) {
		b.complete = true;
		b.queued = false;
		b.sampledTick = now;
		int u = 0;
		for (int i = 0; i < ShipNavBlock.SIZE; i++) if (Float.isNaN(b.floor[i])) u++;
		b.unknown = u;
		sampledBlocks++;
		for (int bx = b.bx - 2; bx <= b.bx + 2; bx++)
			for (int bz = b.bz - 2; bz <= b.bz + 2; bz++) {
				ShipNavBlock n = peek(bx, bz);
				if (n != null) n.invalidate();
			}
	}

	/** The sampled floor of a cell (NaN when unknown or not sampled). Does not queue anything. */
	public float floor(int cx, int cz) {
		ShipNavBlock b = peek(cx >> BLOCK_SHIFT, cz >> BLOCK_SHIFT);
		if (b == null || !b.complete) return Float.NaN;
		return b.floor[((cx & BLOCK_MASK) << BLOCK_SHIFT) | (cz & BLOCK_MASK)];
	}

	/** See {@link ShipNavLayer#clearance(int, int, int)}. */
	double clearance(ShipNavLayer layer, int cx, int cz, int reach) {
		if (!ready(cx, cz, reach)) return -1.0;
		ShipNavBlock b = get(cx >> BLOCK_SHIFT, cz >> BLOCK_SHIFT);
		b.ensureLayers(layers.size());
		if (!b.clearValid[layer.index]) transform(layer, b);
		return b.clear[layer.index][((cx & BLOCK_MASK) << BLOCK_SHIFT) | (cz & BLOCK_MASK)];
	}

	/** Exact Euclidean distance transform of block b for one layer over the 5 x 5 block halo (incomplete halo blocks count as blocked). */
	private void transform(ShipNavLayer layer, ShipNavBlock b) {
		boolean[] blocked = blockedScratch;
		int[] g = gScratch;
		for (int nbx = 0; nbx < 5; nbx++)
			for (int nbz = 0; nbz < 5; nbz++) {
				ShipNavBlock n = peek(b.bx - 2 + nbx, b.bz - 2 + nbz);
				boolean have = n != null && n.complete;
				int ox = nbx << BLOCK_SHIFT, oz = nbz << BLOCK_SHIFT;
				for (int i = 0; i < BLOCK; i++)
					for (int j = 0; j < BLOCK; j++)
						blocked[(ox + i) * W + (oz + j)] = !have || !layer.navigable(n.floor[(i << BLOCK_SHIFT) | j]);
			}
		int inf = CAP_CELLS + 1;
		for (int ix = 0; ix < W; ix++) {
			int base = ix * W, d = inf;
			for (int iz = 0; iz < W; iz++) {
				d = blocked[base + iz] ? 0 : (d < inf ? d + 1 : inf);
				g[base + iz] = d;
			}
			d = inf;
			for (int iz = W - 1; iz >= 0; iz--) {
				d = blocked[base + iz] ? 0 : (d < inf ? d + 1 : inf);
				if (d < g[base + iz]) g[base + iz] = d;
			}
		}
		float[] out = b.clear[layer.index];
		if (out == null) {
			out = new float[ShipNavBlock.SIZE];
			b.clear[layer.index] = out;
		}
		int cap2 = CAP_CELLS * CAP_CELLS;
		for (int i = 0; i < BLOCK; i++) {
			int ix = CAP_CELLS + i;
			for (int j = 0; j < BLOCK; j++) {
				int iz = CAP_CELLS + j, best = cap2;
				for (int dx = 0; dx <= CAP_CELLS && dx * dx < best; dx++) {
					int ga = g[(ix + dx) * W + iz], gb = g[(ix - dx) * W + iz];
					int d2 = dx * dx + ga * ga;
					if (d2 < best) best = d2;
					d2 = dx * dx + gb * gb;
					if (d2 < best) best = d2;
				}
				out[(i << BLOCK_SHIFT) | j] = (float) (Math.sqrt(best) * cell);
			}
		}
		b.clearValid[layer.index] = true;
		transforms++;
	}

	public int blockCount() {
		return blocks.size();
	}

	public int pending() {
		return queue.size() - head;
	}

	/** Drops every sample (world unload). */
	public void clear() {
		blocks.clear();
		queue.clear();
		head = 0;
		last = null;
	}
}
