package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.nio.charset.StandardCharsets;

/** One complete observed chunk. Half-open vertical runs preserve air between terrain, roofs and tree crowns. */
public final class DhGroundObjectChunk {
    public static final int STEP = 1, SIDE = 16, COLUMNS = SIDE * SIDE;
    public static final int MAX_SPANS = 8192, MAX_COLUMN_SPANS = 64, MAX_HEIGHT = 4096;
    public static final int MAX_MATERIALS = 512, MAX_MATERIAL_BYTES = 256, FACE_COUNT = 6;
    /** Faces are ordered -X,+X,-Y,+Y,-Z,+Z. A light byte is (sky << 4) | block. */
    public static final int WEST = 0, EAST = 1, DOWN = 2, UP = 3, NORTH = 4, SOUTH = 5;
    public static final int SOLID = 1, LEAVES = 2, LOG = 3, WATER = 4, LAVA = 5;
    public final int chunkX, chunkZ, minY, maxY;
    public final long revision;
    private final int[] offsets, colors;
    private final short[] bottoms, tops;
    private final byte[] kinds;
    private final String[] palette;
    private final byte[] tintKinds, lights;
    private final short[] materialIds;
    private final int paletteWireBytes;

    public DhGroundObjectChunk(int chunkX, int chunkZ, int minY, int maxY, long revision,
            int[] offsets, short[] bottoms, short[] tops, int[] colors, byte[] kinds) {
        this(chunkX, chunkZ, minY, maxY, revision, offsets, bottoms, tops, colors, kinds,
                new String[]{""}, new byte[]{0}, new short[bottoms.length], legacyLight(bottoms.length));
    }

    public DhGroundObjectChunk(int chunkX, int chunkZ, int minY, int maxY, long revision,
            int[] offsets, short[] bottoms, short[] tops, int[] colors, byte[] kinds,
            String[] palette, byte[] tintKinds, short[] materialIds, byte[] lights) {
        this(chunkX, chunkZ, minY, maxY, revision, offsets, bottoms, tops, colors, kinds,
                palette, tintKinds, materialIds, lights, false);
    }

    /** Only for the decoder's exact-sized arrays. Ownership transfers here;
     * caller-owned buffers and reusable scratch must still be copied. */
    static DhGroundObjectChunk fromDecoded(int cx, int cz, int min, int max, long revision,
            int[] offsets, short[] bottoms, short[] tops, int[] colors, byte[] kinds,
            String[] palette, byte[] tints, short[] ids, byte[] lights) {
        return new DhGroundObjectChunk(cx, cz, min, max, revision, offsets, bottoms, tops,
                colors, kinds, palette, tints, ids, lights, true);
    }

    /** Copy the populated prefix once. No caller-owned arrays escape, even
     * when a worker filled its scratch arrays exactly. */
    static DhGroundObjectChunk snapshot(int cx, int cz, int min, int max, long revision,
            int[] offsets, int count, short[] bottoms, short[] tops, int[] colors, byte[] kinds,
            int used, String[] palette, byte[] modes, short[] ids, byte[] lights) {
        if (count < 0 || count > MAX_SPANS || count > bottoms.length || count > tops.length
                || count > colors.length || count > kinds.length || count > ids.length
                || count * FACE_COUNT > lights.length || used < 0 || used > MAX_MATERIALS
                || used > palette.length || used > modes.length)
            throw new IllegalArgumentException("Invalid object snapshot prefix");
        return new DhGroundObjectChunk(cx, cz, min, max, revision, offsets.clone(),
                Arrays.copyOf(bottoms, count), Arrays.copyOf(tops, count),
                Arrays.copyOf(colors, count), Arrays.copyOf(kinds, count),
                Arrays.copyOf(palette, used), Arrays.copyOf(modes, used),
                Arrays.copyOf(ids, count), Arrays.copyOf(lights, FACE_COUNT * count), true);
    }

    private DhGroundObjectChunk(int chunkX, int chunkZ, int minY, int maxY, long revision,
            int[] offsets, short[] bottoms, short[] tops, int[] colors, byte[] kinds,
            String[] palette, byte[] tintKinds, short[] materialIds, byte[] lights, boolean detached) {
        if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || maxY <= minY || maxY - minY > MAX_HEIGHT)
            throw new IllegalArgumentException("Invalid object chunk height");
        if (offsets.length != COLUMNS + 1 || bottoms.length > MAX_SPANS || tops.length != bottoms.length
                || colors.length != bottoms.length || kinds.length != bottoms.length || offsets[0] != 0
                || offsets[COLUMNS] != bottoms.length || revision < 0)
            throw new IllegalArgumentException("Invalid object chunk arrays");
        if (palette.length > MAX_MATERIALS || tintKinds.length != palette.length || materialIds.length != bottoms.length
                || lights.length != bottoms.length * FACE_COUNT || (bottoms.length != 0 && palette.length == 0))
            throw new IllegalArgumentException("Invalid object material/light arrays");
        int wireBytes = 0;
        for (int i = 0; i < palette.length; i++) {
            if (palette[i] == null || tintKinds[i] < 0 || tintKinds[i] > 7)
                throw new IllegalArgumentException("Invalid object material descriptor");
            int bytes = palette[i].getBytes(StandardCharsets.UTF_8).length;
            if (bytes > MAX_MATERIAL_BYTES) throw new IllegalArgumentException("Invalid object material descriptor");
            wireBytes += 3 + bytes;
            for (int c = 0; c < palette[i].length(); c++) if (Character.isISOControl(palette[i].charAt(c)))
                throw new IllegalArgumentException("Control character in object material");
        }
        for (int column = 0; column < COLUMNS; column++) {
            int from = offsets[column], to = offsets[column + 1], previous = minY;
            if (from < 0 || to < from || to > bottoms.length || to - from > MAX_COLUMN_SPANS)
                throw new IllegalArgumentException("Invalid object column range");
            for (int i = from; i < to; i++) {
                if (bottoms[i] < previous || tops[i] <= bottoms[i] || tops[i] > maxY
                        || kinds[i] < SOLID || kinds[i] > LAVA || (colors[i] & 0xff000000) != 0
                        || (materialIds[i] & 0xffff) >= palette.length)
                    throw new IllegalArgumentException("Invalid object span");
                if (tintKinds[materialIds[i] & 0xffff] >= 5
                        && ((colors[i] & ~0xffff) != 0 || (colors[i] >>> 8) < (colors[i] & 255)))
                    throw new IllegalArgumentException("Invalid object climate colormap index");
                previous = tops[i];
            }
        }
        this.chunkX = chunkX; this.chunkZ = chunkZ; this.minY = minY; this.maxY = maxY; this.revision = revision;
        this.offsets = detached ? offsets : offsets.clone(); this.bottoms = detached ? bottoms : bottoms.clone(); this.tops = detached ? tops : tops.clone();
        this.colors = detached ? colors : colors.clone(); this.kinds = detached ? kinds : kinds.clone();
        this.palette = detached ? palette : palette.clone(); this.tintKinds = detached ? tintKinds : tintKinds.clone(); this.materialIds = detached ? materialIds : materialIds.clone();
        this.lights = detached ? lights : lights.clone();
        this.paletteWireBytes = wireBytes;
    }

    private static byte[] legacyLight(int spans) {
        if (spans < 0 || spans > MAX_SPANS) throw new IllegalArgumentException("Invalid legacy span count");
        byte[] out = new byte[spans * FACE_COUNT]; Arrays.fill(out, (byte) 0xf0); return out;
    }

    public int size() { return bottoms.length; }
    public int offset(int column) { return offsets[column]; }
    public int end(int column) { return offsets[column + 1]; }
    public int bottom(int span) { return bottoms[span]; }
    public int top(int span) { return tops[span]; }
    public int color(int span) { return colors[span]; }
    public int kind(int span) { return kinds[span]; }
    // Detached descriptor strings only. Network decode primes this before enqueueWork.
    // The two LOD consumers share the immutable classification, including for local imports.
    private volatile java.util.function.IntPredicate built;
    public java.util.function.IntPredicate builtPalette() {
        var paletteFlags = built;
        if (paletteFlags == null) built = paletteFlags = classifyPalette();
        return paletteFlags;
    }

    private java.util.function.IntPredicate classifyPalette() {
        boolean[] result = new boolean[palette.length];
        for (int i = 0; i < result.length; i++) {
            String id = palette[i];
            int properties = id.indexOf('[');
            if (properties >= 0) id = id.substring(0, properties);
            result[i] = id.endsWith(":dirt_path") || id.endsWith(":gravel") || id.contains("asphalt")
                    || id.contains("concrete") || id.contains("brick") || id.contains("cobblestone")
                    || id.endsWith("_slab") || id.endsWith("_stairs") || id.endsWith("_planks")
                    || id.endsWith(":packed_mud") || id.endsWith(":smooth_stone") || id.contains("pavement");
        }
        return index -> result[index];
    }

    public int materialCount() { return palette.length; }
    public int paletteWireBytes() { return paletteWireBytes; }
    public String materialName(int index) { return palette[index]; }
    public int materialTint(int index) { return tintKinds[index]; }
    public int materialIndex(int span) { return materialIds[span] & 0xffff; }
    public String material(int span) { return palette[materialIndex(span)]; }
    public int tintKind(int span) { return tintKinds[materialIndex(span)]; }
    public int light(int span, int face) {
        if (face < 0 || face >= FACE_COUNT) throw new IllegalArgumentException("Invalid face");
        return lights[span * FACE_COUNT + face] & 0xff;
    }
    public long estimatedBytes() {
        long bytes = 1152L + size() * 18L + palette.length * 40L + 40 + palette.length;
        for (String name : palette) bytes += name.length() * 2L;
        return bytes;
    }
    public long key() { return key(chunkX, chunkZ); }
    public static long key(int x, int z) { return (x & 0xffffffffL) | ((long) z << 32); }
    public static int x(long key) { return (int) key; }
    public static int z(long key) { return (int) (key >> 32); }
    // Only internally owned, validated snapshots can share these buffers.
    private DhGroundObjectChunk(DhGroundObjectChunk src, long next) {
        if (next < 0) throw new IllegalArgumentException("Invalid object revision");
        chunkX = src.chunkX; chunkZ = src.chunkZ; minY = src.minY; maxY = src.maxY;
        revision = next;
        offsets = src.offsets; colors = src.colors; bottoms = src.bottoms; tops = src.tops;
        kinds = src.kinds; palette = src.palette; tintKinds = src.tintKinds; lights = src.lights;
        materialIds = src.materialIds; paletteWireBytes = src.paletteWireBytes; built = src.built;
    }
    public DhGroundObjectChunk withRevision(long next) {
        return next == revision ? this : new DhGroundObjectChunk(this, next);
    }
    /** A material-only edit is a change too. Revision is deliberately not part of content identity. */
    public boolean sameContent(DhGroundObjectChunk other) {
        return other != null && chunkX == other.chunkX && chunkZ == other.chunkZ && minY == other.minY && maxY == other.maxY
                && Arrays.equals(offsets, other.offsets) && Arrays.equals(bottoms, other.bottoms)
                && Arrays.equals(tops, other.tops) && Arrays.equals(colors, other.colors) && Arrays.equals(kinds, other.kinds)
                && Arrays.equals(palette, other.palette) && Arrays.equals(tintKinds, other.tintKinds)
                && Arrays.equals(materialIds, other.materialIds) && Arrays.equals(lights, other.lights);
    }
}
