package com.yourname.radaraddon.ai.ground;

/**
 * Every chunk column a horizontal segment crosses, walked exactly on the chunk grid (Amanatides-Woo), so a ray that
 * cuts a chunk corner between two samples is still seen. spark fKrdOefO27 (11-03): GroundTacSight.rayClear sampled
 * every 4 blocks, missed such corners, and VS's clip then loaded the chunk on the main thread (getChunkBlocking 0.9 s).
 * When the segment passes exactly through a chunk corner both side cells are checked too (the block clip may touch
 * either). Pure; top-level type (used on the server tick).
 */
public final class ChunkLineLoaded {
	/** Answers whether chunk (cx, cz) is loaded; must not load it. */
	public interface Loaded {
		boolean at(int cx, int cz);
	}

	/** Upper bound on cells walked (a 4096-block ray crosses at most ~512 chunk cells). */
	static final int MAX_CELLS = 1024;

	private ChunkLineLoaded() {}

	/** True when every chunk column the segment (ax,az)-(bx,bz) crosses is loaded. */
	public static boolean all(double ax, double az, double bx, double bz, Loaded loaded) {
		double x0 = ax / 16.0, z0 = az / 16.0, dx = (bx - ax) / 16.0, dz = (bz - az) / 16.0;
		int cx = (int) Math.floor(x0), cz = (int) Math.floor(z0);
		int ex = (int) Math.floor(x0 + dx), ez = (int) Math.floor(z0 + dz);
		if (!loaded.at(cx, cz)) return false;
		int sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
		double inf = Double.POSITIVE_INFINITY;
		double tdx = dx != 0 ? Math.abs(1.0 / dx) : inf, tdz = dz != 0 ? Math.abs(1.0 / dz) : inf;
		double tmx = dx != 0 ? ((dx > 0 ? (cx + 1 - x0) : (x0 - cx)) * tdx) : inf;
		double tmz = dz != 0 ? ((dz > 0 ? (cz + 1 - z0) : (z0 - cz)) * tdz) : inf;
		for (int n = 0; n < MAX_CELLS && (cx != ex || cz != ez); n++) {
			if (Math.min(tmx, tmz) > 1.0) break;
			if (Math.abs(tmx - tmz) < 1e-12) {
				// exact corner: the two side cells as well as the diagonal one
				if (!loaded.at(cx + sx, cz) || !loaded.at(cx, cz + sz)) return false;
				cx += sx;
				cz += sz;
				tmx += tdx;
				tmz += tdz;
			} else if (tmx < tmz) {
				cx += sx;
				tmx += tdx;
			} else {
				cz += sz;
				tmz += tdz;
			}
			if (!loaded.at(cx, cz)) return false;
		}
		return true;
	}
}
