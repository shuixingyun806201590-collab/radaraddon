package com.yourname.radaraddon.dhground.client;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Immutable ownership copied from the opaque vertex bytes before DH uploads them.
 * Positions are DH's unmodified local unsigned-short coordinates (16-byte
 * vertices, four vertices per axis-aligned quad). Never read back GPU memory or
 * visit the DH database. Parsing runs on the existing mesh build/upload caller.
 *
 * Each section contains 64 by 64 source columns. Only fully covered 16-block
 * chunks (or larger aligned squares) are emitted. An isolated subchunk face is
 * not allowed to turn a partially missing section into a fully owned rectangle.
 */
public final class DhGroundDhFootprint {
    public static final String FIELD = "radaraddon$farMeshOpaqueFootprint";
    private static final int STRIDE = 16, QUAD_BYTES = 64, GRID = 64;
    private static final long MAX_BYTES = 64L * 1024 * 1024;
    private static final AtomicLong built = new AtomicLong(), invalid = new AtomicLong();
    final long sectionPos;
    final int[] rectangles;
    final int[] vertexCounts;
    final String error;

    private DhGroundDhFootprint(long pos, int[] rectangles, int[] vertexCounts, String error) {
        this.sectionPos = pos;
        this.rectangles = rectangles;
        this.vertexCounts = vertexCounts;
        this.error = error;
    }

    /** Called at the upload entry, while the producer still owns all CPU bytes. */
    public static Object capture(long pos, Object opaqueBuffers) {
        // Only FarMesh needs world-footprint ownership. Native DH/clouds use the pass depth metadata,
        // so do not parse DH's uploaded vertices in native/off mode.
        if (!com.yourname.radaraddon.dhground.DhGroundConfig.legacyTerrain()) return null;
        try {
            Class<?> positions = Class.forName("com.seibel.distanthorizons.core.pos.DhSectionPos");
            int width = ((Number) positions.getMethod("getBlockWidth", long.class).invoke(null, pos)).intValue();
            int x = ((Number) positions.getMethod("getMinCornerBlockX", long.class).invoke(null, pos)).intValue();
            int z = ((Number) positions.getMethod("getMinCornerBlockZ", long.class).invoke(null, pos)).intValue();
            return decode(pos, x, z, width, opaqueBuffers);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            invalid.incrementAndGet();
            return new DhGroundDhFootprint(pos, new int[0], new int[0], ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static DhGroundDhFootprint decode(long pos, int x, int z, int width, Object opaqueBuffers) {
        if (width < GRID || width > 32768 || (width & (width - 1)) != 0
                || Math.floorMod(x, width) != 0 || Math.floorMod(z, width) != 0
                || (long) x + width > Integer.MAX_VALUE || (long) z + width > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Unsupported DH section bounds");
        if (!(opaqueBuffers instanceof List<?> buffers))
            throw new IllegalArgumentException("Missing DH opaque CPU buffers");
        if (buffers.size() > 4096) throw new IllegalArgumentException("Too many DH opaque CPU buffers");
        int cell = width / GRID;
        BitSet columns = new BitSet(GRID * GRID);
        int[] vertexCounts = new int[buffers.size()];
        int bufferIndex = 0;
        long bytes = 0;
        for (Object item : buffers) {
            if (!(item instanceof ByteBuffer original)) throw new IllegalArgumentException("Invalid DH CPU buffer");
            // duplicate preserves ownership of position/limit; order must be copied explicitly.
            ByteBuffer data = original.duplicate().order(original.order());
            int start = data.position(), end = data.limit();
            bytes += end - start;
            if ((end - start) % QUAD_BYTES != 0 || bytes > MAX_BYTES)
                throw new IllegalArgumentException("Unsupported DH vertex buffer length");
            vertexCounts[bufferIndex++] = (end - start) / STRIDE;
            for (int q = start; q < end; q += QUAD_BYTES) {
                int normal = data.get(q + 13) & 255;
                if (normal > 5) throw new IllegalArgumentException("Unsupported DH normal index");
                if (normal > 1) continue; // A vertical wall has no ground-plane area.
                int minX = width, minZ = width, maxX = 0, maxZ = 0;
                int y = Short.toUnsignedInt(data.getShort(q + 2));
                for (int vertex = 0; vertex < 4; vertex++) {
                    int at = q + vertex * STRIDE;
                    int vx = Short.toUnsignedInt(data.getShort(at));
                    int vz = Short.toUnsignedInt(data.getShort(at + 4));
                    if ((data.get(at + 13) & 255) != normal || Short.toUnsignedInt(data.getShort(at + 2)) != y
                            || vx > width || vz > width || vx % cell != 0 || vz % cell != 0)
                        throw new IllegalArgumentException("Unsupported DH horizontal quad layout");
                    minX = Math.min(minX, vx); maxX = Math.max(maxX, vx);
                    minZ = Math.min(minZ, vz); maxZ = Math.max(maxZ, vz);
                }
                if (minX == maxX || minZ == maxZ) throw new IllegalArgumentException("Degenerate DH horizontal quad");
                int corners = 0;
                for (int vertex = 0; vertex < 4; vertex++) {
                    int at = q + vertex * STRIDE;
                    int vx = Short.toUnsignedInt(data.getShort(at)), vz = Short.toUnsignedInt(data.getShort(at + 4));
                    if ((vx != minX && vx != maxX) || (vz != minZ && vz != maxZ))
                        throw new IllegalArgumentException("Non-rectangular DH horizontal quad");
                    corners |= 1 << ((vx == maxX ? 1 : 0) | (vz == maxZ ? 2 : 0));
                }
                if (corners != 15) throw new IllegalArgumentException("Incomplete DH horizontal quad");
                for (int row = minZ / cell; row < maxZ / cell; row++)
                    columns.set(row * GRID + minX / cell, row * GRID + maxX / cell);
            }
        }
        // At most 4096 leaves. Compression cannot create coverage across a gap.
        int[] output = new int[Math.min(GRID * GRID, (width / 16) * (width / 16)) * 3];
        int written = collect(columns, 0, 0, GRID, x, z, cell, output, 0);
        built.incrementAndGet();
        return new DhGroundDhFootprint(pos, Arrays.copyOf(output, written), vertexCounts, null);
    }

    private static int collect(BitSet columns, int gx, int gz, int size, int x, int z, int cell, int[] output, int written) {
        if (size * cell < 16) return written;
        boolean full = true, any = false;
        for (int row = gz; row < gz + size; row++) {
            int begin = row * GRID + gx, end = begin + size;
            if (columns.nextClearBit(begin) < end) full = false;
            int set = columns.nextSetBit(begin);
            if (set >= begin && set < end) any = true;
        }
        if (full) {
            output[written++] = x + gx * cell;
            output[written++] = z + gz * cell;
            output[written++] = size * cell;
        } else if (any && size > 1) {
            int half = size / 2;
            written = collect(columns, gx, gz, half, x, z, cell, output, written);
            written = collect(columns, gx + half, gz, half, x, z, cell, output, written);
            written = collect(columns, gx, gz + half, half, x, z, cell, output, written);
            written = collect(columns, gx + half, gz + half, half, x, z, cell, output, written);
        }
        return written;
    }

    /** Any new or rejected upload invalidates the following frame's ownership shortcut. */
    static long revision() { return built.get() + invalid.get(); }

    public static String status() {
        return "opaque footprints " + built.get() + ", invalid " + invalid.get();
    }
}
