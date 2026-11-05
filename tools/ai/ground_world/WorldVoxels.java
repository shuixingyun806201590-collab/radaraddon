import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * GV-20: an offline block world — a base terrain (the generator's scene: ground, water, trunks) with the generator's blocks laid over it
 * (a later write at the same block wins, as in the game), read by {@link WorldClassify} the way the game reads a loaded chunk. The
 * MOTION_BLOCKING_NO_LEAVES heightmap top is worked out per column from the blocks ({@link WorldBlocks.Props#motionBlocking}) and cached
 * (the world is not edited once classified). Default package, no Minecraft classes.
 */
final class WorldVoxels {
	/** The scene under the generator's blocks. */
	interface Base {
		/** Block id at (x, y, z), null = air. */
		String at(int x, int y, int z);

		/** Highest y of the base column that may hold a block (the scan for the heightmap starts here). */
		int high(int x, int z);
	}

	static final int MIN_Y = 0;
	final Base base;
	private final Map<Long, TreeMap<Integer, String>> over = new HashMap<>();
	private final Map<Long, Integer> tops = new HashMap<>();
	long writes;

	WorldVoxels(Base base) {
		this.base = base;
	}

	static long col(int x, int z) {
		return ((long) x << 32) ^ (z & 0xffffffffL);
	}

	/** Lays a block (id; "minecraft:air" or "air" clears). */
	void set(int x, int y, int z, String id) {
		over.computeIfAbsent(col(x, z), k -> new TreeMap<>()).put(y, id);
		tops.remove(col(x, z));
		writes++;
	}

	/** What the overlay holds at a block (null = nothing laid there). */
	String laid(int x, int y, int z) {
		TreeMap<Integer, String> c = over.get(col(x, z));
		return c == null ? null : c.get(y);
	}

	String at(int x, int y, int z) {
		TreeMap<Integer, String> c = over.get(col(x, z));
		if (c != null) {
			String s = c.get(y);
			if (s != null) return s;
		}
		return base.at(x, y, z);
	}

	WorldBlocks.Props props(int x, int y, int z) {
		return WorldBlocks.of(at(x, y, z));
	}

	/** Top block y of the MOTION_BLOCKING_NO_LEAVES heightmap ({@code chunk.getHeight}); MIN_Y − 1 for an empty column. */
	int top(int x, int z) {
		Integer t = tops.get(col(x, z));
		if (t != null) return t;
		TreeMap<Integer, String> c = over.get(col(x, z));
		int hi = base.high(x, z);
		if (c != null && !c.isEmpty()) hi = Math.max(hi, c.lastKey());
		int y = hi;
		while (y >= MIN_Y && !props(x, y, z).motionBlocking()) y--;
		tops.put(col(x, z), y);
		return y;
	}

	int columns() {
		return over.size();
	}
}
