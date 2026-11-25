package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: the rough ground of one square of land, 128 blocks a side, as the server works it out for a client that
 * draws it far ahead of a fast aircraft: a height every CELL blocks and the biome there. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * Heights are kept for one row of cells more on every side than the tile has: a cell is drawn down to the lowest of
 * the four next to it, so that a slope shows no gaps, and the cells at the edge need their neighbours of the next tile
 * for that.
 * <p>
 * DH-B2-P2 (PL-025 7c): four tiers, each tile 8 x 8 cells: tier 0 64 blocks (cells of 8), tier 1 128 (16), tier 2 256
 * (32), tier 3 512 (64). A tile of tier t+1 is exactly four of tier t (tile coordinates times two); see {@link DhGroundLane}
 * for which tier is drawn where. The constants SIZE and CELL are tier 1's ({@link #LEGACY}: the one tier there was before,
 * whose keys {@link #key(int, int)} still makes).
 */
public final class DhGroundTile {
	/** Blocks a side, blocks a cell, cells a side, heights a side. */
	public static final int SIZE = 128, CELL = 16, N = SIZE / CELL, LATTICE = N + 2;
	/** A height that says: no ground here (nothing solid at the bottom of the world: the void, or under a floating island). Such a cell is not drawn. */
	public static final short NONE = Short.MIN_VALUE;
	/**
	 * Tiers a key and the packets may carry: 0 (finest) to TIERS - 1; nine since FAR-MESH (PL-025 7e: cells of 8 to 2048 blocks).
	 * The block drawing ({@link DhGroundLane#tiers}, the groups) uses the first BLOCK_TIERS of them.
	 */
	public static final int TIERS = 9, BLOCK_TIERS = 4;
	/** The tier of 128-block tiles, the only one before DH-B2-P2. */
	public static final int LEGACY = 1;
	/** Tile coordinates fit in this many bits, signed (a world of 30 million blocks needs 19 at tier 0). */
	private static final int COORD_BITS = 30;
	public final int tier, tx, tz;
	/** The world's sea level and its lowest y. */
	public final short sea, floor;
	/** LATTICE x LATTICE, see {@link #at}: the highest solid y of the bare ground in the middle of the cell. */
	public final short[] heights;
	/** N x N: the biome's number in the world's registry (the same on both ends), -1 where unknown. */
	public final short[] biomes;
	/**
	 * FAR-MESH colour ({@link DhGroundColours}): the biome numbers the codes name (at most PALETTE), and SIDE x SIDE codes; both
	 * null when not worked out.
	 */
	public final short[] palette;
	public final byte[] colours;
	/**
	 * FAR-MESH truth (Fable 11-24): per colour sample what the loaded world has on top there, read by the server on its own
	 * thread ({@link DhGroundTruth}): 0 none (the rules' colour), TRUTH_LEAVES woods (the biome's leaves), else TRUTH_RGB | the
	 * top block's map colour. Null: none of the tile's samples. Only with colours.
	 */
	public final int[] truth;
	/**
	 * FAR-MESH corner sampling (v7, 11-25): CORNERS x CORNERS, corner (i, j) at (tx size + i cell, tz size + j cell), i and j -1 to
	 * N: the highest solid y there as {@link #heights} has it at the cells' middles (NONE: no ground). The same world place in
	 * every tile and tier that has it, worked out the same way: neighbouring tiles share their edge's corners bit for bit. Null:
	 * not worked out (the boxes' tiles; DhGroundMeshMath then takes the four cells' mean, as before v7).
	 */
	public final short[] corners;
	/**
	 * FM2-1b (11-25), on the side that has them only (not sent): where each corner's and each cell's height came from, 0 the loaded
	 * world (L0), 1 Distant Horizons (L1), 2 the generator (L2/L3, null: all of them); and the water's top y at each corner where
	 * the true column has water (NO_WATER: none; null: none known). DhGroundTruthApply.
	 */
	public final byte[] cornerFrom, heightFrom;
	public final short[] cornerWater;
	/** Client-only measured L1 crown tops (inclusive block y), NONE where unavailable. Not terrain or water and never serialized. */
	public final short[] cornerCanopy, heightCanopy;
	/** Optional packed measured leaf bottom (relative to ground) and occupied thickness. Zero unknown. */
	public final short[] cornerCrownProfile, heightCrownProfile;
	/** A successful dry/wet sample with no leaf crown, distinct from missing evidence (NONE). */
	public static final short NO_CROWN = Short.MIN_VALUE + 1;
	/** FM2-1b adaptive cells (11-25; meshAdaptive, tier 0): split flags and the samples they need (DhGroundFine); null: none. */
	public final DhGroundFine fine;
	public static final short NO_WATER = Short.MIN_VALUE;
	/** Corners a side: 0 to N, and a ring about them (-1 and N + 1: the neighbours' first inner corners, for the client's corner curvature (AO) on a tile's edge, the same from either side). */
	public static final int CORNERS = N + 3;
	public static final int TRUTH_RGB = 0x01000000, TRUTH_LEAVES = 0x02000000;

	public DhGroundTile(int tx, int tz, short sea, short floor, short[] heights, short[] biomes) {
		this(LEGACY, tx, tz, sea, floor, heights, biomes);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes) {
		this(tier, tx, tz, sea, floor, heights, biomes, null, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours) {
		this(tier, tx, tz, sea, floor, heights, biomes, palette, colours, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth) {
		this(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth, short[] corners) {
		this(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, null, null, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth, short[] corners, byte[] cornerFrom, byte[] heightFrom, short[] cornerWater) {
		this(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth, short[] corners, byte[] cornerFrom, byte[] heightFrom, short[] cornerWater, DhGroundFine fine) {
		this(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, fine, null, null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth, short[] corners, byte[] cornerFrom, byte[] heightFrom, short[] cornerWater, DhGroundFine fine, short[] cornerCanopy, short[] heightCanopy) {
		this(tier,tx,tz,sea,floor,heights,biomes,palette,colours,truth,corners,cornerFrom,heightFrom,cornerWater,fine,cornerCanopy,heightCanopy,null,null);
	}

	public DhGroundTile(int tier, int tx, int tz, short sea, short floor, short[] heights, short[] biomes, short[] palette, byte[] colours, int[] truth, short[] corners, byte[] cornerFrom, byte[] heightFrom, short[] cornerWater, DhGroundFine fine, short[] cornerCanopy, short[] heightCanopy, short[] cornerCrownProfile, short[] heightCrownProfile) {
		if (cornerCrownProfile!=null && (cornerCanopy==null || cornerCrownProfile.length!=cornerCanopy.length)
			|| heightCrownProfile!=null && (heightCanopy==null || heightCrownProfile.length!=heightCanopy.length))
			throw new IllegalArgumentException("rough ground crown profiles");
		this.cornerCrownProfile=cornerCrownProfile;
		this.heightCrownProfile=heightCrownProfile;
		if (cornerCanopy != null && (corners == null || cornerCanopy.length != corners.length) || heightCanopy != null && heightCanopy.length != LATTICE * LATTICE)
			throw new IllegalArgumentException("rough ground canopy samples");
		this.cornerCanopy = cornerCanopy;
		this.heightCanopy = heightCanopy;
		if (fine != null && corners == null) throw new IllegalArgumentException("rough ground fine samples without corners");
		this.fine = fine;
		if (cornerFrom != null && (corners == null || cornerFrom.length != corners.length) || heightFrom != null && heightFrom.length != LATTICE * LATTICE || cornerWater != null && (corners == null || cornerWater.length != corners.length))
			throw new IllegalArgumentException("rough ground sources");
		this.cornerFrom = cornerFrom;
		this.heightFrom = heightFrom;
		this.cornerWater = cornerWater;
		if (corners != null && corners.length != CORNERS * CORNERS) throw new IllegalArgumentException("rough ground corners " + corners.length);
		this.corners = corners;
		if (truth != null && (colours == null || truth.length != DhGroundColours.SIDE * DhGroundColours.SIDE)) throw new IllegalArgumentException("rough ground truth");
		this.truth = truth;
		if (heights.length != LATTICE * LATTICE || biomes.length != N * N) throw new IllegalArgumentException("rough ground tile " + heights.length + " " + biomes.length);
		if ((palette == null) != (colours == null) || colours != null && (colours.length != DhGroundColours.SIDE * DhGroundColours.SIDE || palette.length > DhGroundColours.PALETTE))
			throw new IllegalArgumentException("rough ground colours");
		this.palette = palette;
		this.colours = colours;
		if (tier < 0 || tier >= TIERS) throw new IllegalArgumentException("rough ground tier " + tier);
		this.tier = tier;
		this.tx = tx;
		this.tz = tz;
		this.sea = sea;
		this.floor = floor;
		this.heights = heights;
		this.biomes = biomes;
	}

	/** This tile with `truth` (the same arrays otherwise: tiles are not changed once made). */
	public DhGroundTile withTruth(int[] truth) {
		return new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, fine, cornerCanopy, heightCanopy,cornerCrownProfile,heightCrownProfile);
	}

	/** This tile with its samples (and their sources and water) replaced (DhGroundTruthApply). */
	public DhGroundTile withSamples(short[] heights, short[] corners, byte[] heightFrom, byte[] cornerFrom, short[] cornerWater) {
		// Callers replacing ground without crown evidence must not leave stale
		// canopy attached to a changed sample. TruthApply uses the overload.
		return withSamples(heights, corners, heightFrom, cornerFrom, cornerWater, null, null);
	}

	public DhGroundTile withSamples(short[] heights, short[] corners, byte[] heightFrom, byte[] cornerFrom, short[] cornerWater, short[] cornerCanopy, short[] heightCanopy) {
		return withSamples(heights,corners,heightFrom,cornerFrom,cornerWater,cornerCanopy,heightCanopy,null,null);
	}

	public DhGroundTile withSamples(short[] heights, short[] corners, byte[] heightFrom, byte[] cornerFrom, short[] cornerWater, short[] cornerCanopy, short[] heightCanopy, short[] cornerCrownProfile, short[] heightCrownProfile) {
		return new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, fine, cornerCanopy, heightCanopy,cornerCrownProfile,heightCrownProfile);
	}

	/** This tile with corner samples (CORNERS x CORNERS); without corners, no fine samples either. */
	public DhGroundTile withCorners(short[] corners) {
		return new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, corners == null ? null : fine, corners == this.corners ? cornerCanopy : null, heightCanopy,corners==this.corners?cornerCrownProfile:null,heightCrownProfile);
	}

	/** This tile with fine samples (DhGroundFine; null: none). */
	public DhGroundTile withFine(DhGroundFine fine) {
		return new DhGroundTile(tier, tx, tz, sea, floor, heights, biomes, palette, colours, truth, corners, cornerFrom, heightFrom, cornerWater, fine, cornerCanopy, heightCanopy,cornerCrownProfile,heightCrownProfile);
	}

	/** Corner (i, j)'s sample, i and j -1 to N + 1 (NONE: no ground). Only with corners. */
	public int corner(int i, int j) {
		return corners[(i + 1) * CORNERS + j + 1];
	}

	/** A tile's key of the 128-block tier ({@link #LEGACY}). */
	public static long key(int tx, int tz) {
		return key(LEGACY, tx, tz);
	}

	/**
	 * Tier in the top four bits (60 to 63, read unsigned: room for sixteen tiers, PL-025 7d/7e's nine among them, without another
	 * channel version), then x and z in 30 bits each (signed: half a billion tiles either way, past the 30 million blocks of a world
	 * at any tier).
	 */
	public static long key(int tier, int tx, int tz) {
		long mask = (1L << COORD_BITS) - 1;
		return (long) tier << 2 * COORD_BITS | (tx & mask) << COORD_BITS | (tz & mask);
	}

	public static int keyTier(long key) {
		return (int) (key >>> 2 * COORD_BITS);
	}

	public static int keyX(long key) {
		return (int) (key << 64 - 2 * COORD_BITS >> 64 - COORD_BITS);
	}

	public static int keyZ(long key) {
		return (int) (key << 64 - COORD_BITS >> 64 - COORD_BITS);
	}

	public long key() {
		return key(tier, tx, tz);
	}

	/** Blocks a side of a tile of this tier; blocks a cell. */
	public static int size(int tier) {
		return SIZE >> LEGACY << tier;
	}

	public static int cell(int tier) {
		return CELL >> LEGACY << tier;
	}

	public int size() {
		return size(tier);
	}

	public int cell() {
		return cell(tier);
	}

	/** No tile: a tier that is never used (15), x and z -1. (Long.MIN_VALUE would be tier 8's tile 0, 0.) */
	public static final long NONE_KEY = -1L;

	/** The key of the tile of the next tier up that holds this one ({@link #NONE_KEY} at the top tier). */
	public static long parent(long key) {
		int t = keyTier(key);
		return t + 1 >= TIERS ? NONE_KEY : key(t + 1, Math.floorDiv(keyX(key), 2), Math.floorDiv(keyZ(key), 2));
	}

	/** One of the four tiles of the tier below (k from 0 to 3); only for tier 1 and up. */
	public static long child(long key, int k) {
		int t = keyTier(key);
		return key(t - 1, keyX(key) * 2 + (k & 1), keyZ(key) * 2 + (k >> 1));
	}

	/** The middle of a tile along either axis (blocks). */
	public static double centre(int tier, int t) {
		return t * (double) size(tier) + size(tier) / 2.0;
	}

	/** Where the height of cell (i, j) is kept; i and j from -1 to N. */
	public static int at(int i, int j) {
		return (i + 1) * LATTICE + j + 1;
	}

	/** The middle of cell i of tile t, along either axis (blocks). */
	public static int middle(int t, int i) {
		return middle(LEGACY, t, i);
	}

	public static int middle(int tier, int t, int i) {
		return t * size(tier) + i * cell(tier) + cell(tier) / 2;
	}

	public int height(int i, int j) {
		return heights[at(i, j)];
	}

	/** Is there ground in cell (i, j)? */
	public boolean has(int i, int j) {
		return heights[at(i, j)] != NONE;
	}

	/** How far down cell (i, j) is drawn: under the lowest of the four next to it and under itself. (One next to it that has no ground says nothing: the cell is not drawn down into the void for it.) */
	public int foot(int i, int j) {
		int low = height(i, j);
		if (has(i - 1, j)) low = Math.min(low, height(i - 1, j));
		if (has(i + 1, j)) low = Math.min(low, height(i + 1, j));
		if (has(i, j - 1)) low = Math.min(low, height(i, j - 1));
		if (has(i, j + 1)) low = Math.min(low, height(i, j + 1));
		return Math.max(floor, low - 2);
	}

	/** Has no cell of it any ground? */
	public boolean empty() {
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;
		return true;
	}

	public int biome(int i, int j) {
		return biomes[i * N + j];
	}
}
