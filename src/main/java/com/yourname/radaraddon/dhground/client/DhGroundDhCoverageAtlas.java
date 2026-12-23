package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;

/** Exact union of aligned, power-of-two world rectangles; no Minecraft or GL dependency. */
final class DhGroundDhCoverageAtlas {
    static final int MAX_LEVELS = 27; // widths 16 .. 2^30 blocks
    static final int MAX_TEXELS = 1 << 20;
    static final int MAX_RECTANGLES = 262144;
    private static final long CELL_MASK = (1L << 28) - 1;
    private long[] previous = new long[0], pending = new long[0];
    private int previousCount = -1;
    private int[] input = new int[0];
    private int inputCount=-1, lastDh, lastNear, lastFine, lastSurface, lastLimit;
    private final int[] minimumX = new int[MAX_LEVELS], minimumZ = new int[MAX_LEVELS];
    private final int[] maximumX = new int[MAX_LEVELS], maximumZ = new int[MAX_LEVELS];
    private final int[] columns = new int[MAX_LEVELS], rows = new int[MAX_LEVELS], offset = new int[MAX_LEVELS];
    private final boolean[] used = new boolean[MAX_LEVELS];
    private int[] pixels = new int[8];
    private int width = 1, height = 2, levels;
    private long externalFingerprint;
    // Render-thread scheduling revisits adjacent columns for multiple object groups.
    // Each entry stores both signed 28-bit chunk coordinates, a valid bit and all four owner bits.
    private final long[] recent = new long[64 * 64];

    /** Return true only when texels changed. Inputs are (min block X, min block Z, width). */
    boolean update(int[] rectangles, int count, int maxTextureSize) {
        return update(rectangles, count, maxTextureSize, count);
    }

    /** Keep DH and vanilla proofs distinct so a DH range cap never removes real vanilla ownership. */
    boolean update(int[] rectangles, int count, int maxTextureSize, int dhCount) {
        return update(rectangles, count, maxTextureSize, dhCount, count - dhCount);
    }

    /** B belongs only to complete uploaded object transactions, separately from R/G external owners. */
    boolean update(int[] rectangles, int count, int maxTextureSize, int dhCount, int nearCount) {
        return update(rectangles, count, maxTextureSize, dhCount, nearCount, count - dhCount - nearCount);
    }

    /** Fine B and coarse A both suppress prediction; only complete fine B suppresses a coarse parent. */
    boolean update(int[] rectangles, int count, int maxTextureSize, int dhCount, int nearCount, int fineCount) {
        return update(rectangles, count, maxTextureSize, dhCount, nearCount, fineCount, count - dhCount - nearCount - fineCount);
    }

    /** Coarse A=1 is renderable source, A=2 is a complete empty chunk: both remove prediction, only 1 admits a wide cell. */
    boolean update(int[] rectangles, int count, int maxTextureSize, int dhCount, int nearCount, int fineCount, int coarseSurfaceCount) {
        if (coarseSurfaceCount < 0 || coarseSurfaceCount > count - dhCount - nearCount - fineCount) throw new IllegalArgumentException("Invalid coarse surface rectangle count");
        if (fineCount < 0 || fineCount > count - dhCount - nearCount) throw new IllegalArgumentException("Invalid fine rectangle count");
        if (dhCount < 0 || dhCount > count) throw new IllegalArgumentException("Invalid DH rectangle count");
        if (nearCount < 0 || nearCount > count - dhCount) throw new IllegalArgumentException("Invalid vanilla rectangle count");
        if (count < 0 || count > MAX_RECTANGLES || (long) count * 3 > rectangles.length)
            throw new IllegalArgumentException("DH ownership rectangle capacity: " + count);
        if (maxTextureSize < MAX_LEVELS) throw new IllegalArgumentException("DH ownership texture limit: " + maxTextureSize);
        // Compare the ordered input before packing/sorting. No hash collisions or
        // accidental reuse when only the owner boundaries or the GL limit changed.
        if (inputCount==count && lastDh==dhCount && lastNear==nearCount && lastFine==fineCount
                && lastSurface==coarseSurfaceCount && lastLimit==maxTextureSize
                && Arrays.equals(input,0,count*3,rectangles,0,count*3)) return false;
        int oldCount = inputCount;
        inputCount=-1;
        if (pending.length < count) pending = new long[capacity(count, MAX_RECTANGLES)];
        // Signed packed order: empty coarse (negative), DH, near, fine, solid coarse.
        // Reuse each unchanged source independently, including when a preceding
        // source grew or shrank. Compare all triples, never just their hashes.
        int coarse = dhCount + nearCount + fineCount;
        int oldCoarse = lastDh + lastNear + lastFine;
        boolean reuse = oldCount >= 0 && previousCount >= 0;
        int unique = append(rectangles, coarse + coarseSurfaceCount, count - coarse - coarseSurfaceCount,
                oldCoarse + lastSurface, reuse ? oldCount - oldCoarse - lastSurface : -1, 7, 0);
        unique = append(rectangles, 0, dhCount, 0, reuse ? lastDh : -1, 0, unique);
        unique = append(rectangles, dhCount, nearCount, lastDh, reuse ? lastNear : -1, 1, unique);
        unique = append(rectangles, dhCount + nearCount, fineCount, lastDh + lastNear, reuse ? lastFine : -1, 2, unique);
        unique = append(rectangles, coarse, coarseSurfaceCount, oldCoarse, reuse ? lastSurface : -1, 3, unique);
        if (unique == previousCount && lastLimit==maxTextureSize && Arrays.equals(pending, 0, unique, previous, 0, unique)) {
            remember(rectangles,count,maxTextureSize,dhCount,nearCount,fineCount,coarseSurfaceCount);
            return false;
        }
        // A failed resize below may already have changed the layout arrays.
        previousCount=-1;
        Arrays.fill(recent, 0L);
        Arrays.fill(used, false);
        Arrays.fill(minimumX, Integer.MAX_VALUE); Arrays.fill(minimumZ, Integer.MAX_VALUE);
        Arrays.fill(maximumX, Integer.MIN_VALUE); Arrays.fill(maximumZ, Integer.MIN_VALUE);
        int nextLevels = 0;
        for (int i = 0; i < unique; i++) {
            long key = pending[i]; int level = (int) (key & 31), x = x(key), z = z(key);
            if (!used[level]) { used[level] = true; nextLevels++; }
            minimumX[level] = Math.min(minimumX[level], x); minimumZ[level] = Math.min(minimumZ[level], z);
            maximumX[level] = Math.max(maximumX[level], x); maximumZ[level] = Math.max(maximumZ[level], z);
        }
        int nextWidth = Math.max(1, nextLevels), nextHeight = 2;
        for (int level = 0; level < MAX_LEVELS; level++) if (used[level]) {
            columns[level] = ((maximumX[level] - minimumX[level]) >> level) + 1;
            rows[level] = ((maximumZ[level] - minimumZ[level]) >> level) + 1;
            if (columns[level] > maxTextureSize || rows[level] > maxTextureSize - nextHeight)
                throw new IllegalArgumentException("DH ownership atlas extent exceeds GPU limit");
            offset[level] = nextHeight;
            nextWidth = Math.max(nextWidth, columns[level]); nextHeight += rows[level];
        }
        long texels = (long) nextWidth * nextHeight;
        if (texels > MAX_TEXELS) throw new IllegalArgumentException("DH ownership atlas capacity: " + texels + " texels");
        int values = (int) texels * 4;
        if (pixels.length < values) pixels = new int[capacity(values, MAX_TEXELS * 4)];
        else Arrays.fill(pixels, 0, values, 0);
        int header = 0;
        for (int level = 0; level < MAX_LEVELS; level++) if (used[level]) {
            int at = header * 4;
            pixels[at] = minimumX[level]; pixels[at + 1] = minimumZ[level];
            pixels[at + 2] = level; pixels[at + 3] = offset[level];
            at = (nextWidth + header++) * 4;
            pixels[at] = columns[level]; pixels[at + 1] = rows[level];
        }
        for (int i = 0; i < unique; i++) {
            long key = pending[i]; int level = (int) (key & 31);
            int cx = (x(key) - minimumX[level]) >> level, cz = (z(key) - minimumZ[level]) >> level;
            pixels[((offset[level] + cz) * nextWidth + cx) * 4 + (int) ((key >>> 61) & 3)] |= key < 0 ? 2 : 1;
        }
        long[] old = previous; previous = pending; pending = old;
        remember(rectangles,count,maxTextureSize,dhCount,nearCount,fineCount,coarseSurfaceCount);
        previousCount = unique; width = nextWidth; height = nextHeight; levels = nextLevels;
        long fingerprint = 0xcbf29ce484222325L;
        for (int i = 0; i < unique; i++) if (((previous[i] >>> 61) & 3) < 2)
            fingerprint = (fingerprint ^ previous[i]) * 0x100000001b3L;
        externalFingerprint = fingerprint;
        return true;
    }

    private static int x(long key) { return ((int) ((key >>> 33) & CELL_MASK) << 4) >> 4; }
    private static int z(long key) { return ((int) ((key >>> 5) & CELL_MASK) << 4) >> 4; }
    private int boundary(long key) {
        int lo = 0, hi = previousCount;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (previous[mid] < key) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private int append(int[] source, int start, int n, int oldStart, int oldLength, int owner, int base) {
        if (n == 0) return base;
        long prefix = (long) owner << 61;
        if (n == oldLength && Arrays.equals(input, oldStart * 3, (oldStart + n) * 3,
                source, start * 3, (start + n) * 3)) {
            int from = owner == 7 ? 0 : boundary(prefix);
            int to = owner == 3 ? previousCount : boundary(owner == 7 ? 0L : (long)(owner + 1) << 61);
            System.arraycopy(previous, from, pending, base, to - from);
            return base + to - from;
        }
        for (int i = 0, j = start * 3; i < n; i++, j += 3) {
            int x = source[j], z = source[j + 1], size = source[j + 2];
            if (size < 16 || (size & (size - 1)) != 0 || Math.floorMod(x, size) != 0 || Math.floorMod(z, size) != 0
                    || (long) x + size > Integer.MAX_VALUE || (long) z + size > Integer.MAX_VALUE)
                throw new IllegalArgumentException("Invalid DH ownership rectangle: " + x + "," + z + "/" + size);
            pending[base + i] = prefix | (((long) (x >> 4) & CELL_MASK) << 33)
                    | (((long) (z >> 4) & CELL_MASK) << 5) | (Integer.numberOfTrailingZeros(size) - 4);
        }
        Arrays.sort(pending, base, base + n);
        int end = base;
        for (int i = base; i < base + n; i++)
            if (end == base || pending[i] != pending[end - 1]) pending[end++] = pending[i];
        return end;
    }

    // During flight, ownership grows a handful of rectangles at a time. Reuse
    // scratch storage across adjacent sizes, without raising any hard ceiling.
    static int capacity(int needed, int limit) {
        return Math.min(limit, needed + Math.min(65536, Math.max(64, needed >>> 2)));
    }

    private void remember(int[] source,int count,int limit,int dh,int near,int fine,int surface) {
        if(input.length<count*3)input=new int[capacity(count, MAX_RECTANGLES)*3];
        System.arraycopy(source,0,input,0,count*3);
        lastDh=dh; lastNear=near; lastFine=fine; lastSurface=surface; lastLimit=limit;
        inputCount=count;
    }

    void invalidate() { inputCount=previousCount=-1; Arrays.fill(recent, 0L); }
    int width() { return width; }
    int height() { return height; }
    int levels() { return levels; }
    int[] pixels() { return pixels; }
    /** R/G only: adding or retiring an object B claim must not wake a residency retry loop. */
    long externalFingerprint() { return externalFingerprint; }

    /** Exact integer lookup for scheduling only; fragment ownership remains the shader's decision. */
    int owners(int chunkX, int chunkZ) {
        if (levels < 2 || previousCount < 0 || chunkX != (chunkX << 4 >> 4) || chunkZ != (chunkZ << 4 >> 4))
            return lookup(chunkX, chunkZ);
        int slot = (chunkX & 63) | ((chunkZ & 63) << 6);
        long tag = (1L << 60) | ((chunkX & CELL_MASK) << 32) | ((chunkZ & CELL_MASK) << 4);
        long saved = recent[slot];
        if ((saved & ~15L) == tag) return (int) saved & 15;
        int mask = lookup(chunkX, chunkZ);
        recent[slot] = tag | mask;
        return mask;
    }

    private int lookup(int chunkX, int chunkZ) {
        int owners = 0;
        for (int level = 0; level < levels; level++) {
            int h = level * 4, size = (width + level) * 4;
            long dx = (long) chunkX - pixels[h], dz = (long) chunkZ - pixels[h + 1];
            if (dx < 0 || dz < 0) continue;
            long x = dx >> pixels[h + 2], z = dz >> pixels[h + 2];
            if (x >= pixels[size] || z >= pixels[size + 1]) continue;
            int at = (int) ((z + pixels[h + 3]) * width + x) * 4;
            if (pixels[at] != 0) owners |= 1;
            if (pixels[at + 1] != 0) owners |= 2;
            if (pixels[at + 2] != 0) owners |= 4;
            if (pixels[at + 3] != 0) owners |= 8;
        }
        return owners;
    }
}

