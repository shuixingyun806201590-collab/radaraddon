package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Convert ordered DH spans without expanding all 256 x worldHeight voxels. No worker access to live chunks. */
final class DhGroundObjectRunReader {
    private final List<DhGroundObjectColumnData>[] columns;
    private final int[] surface = new int[256], offsets = new int[257];
    private final int sky, minY;
    private final DhGroundObjectSnapshot tints;
    private final IdentityHashMap<BlockState, DhGroundObjectMaterial> materials = new IdentityHashMap<>();
    private final IdentityHashMap<BlockState, int[]> indices = new IdentityHashMap<>();
    private final String[] palette = new String[DhGroundObjectChunk.MAX_MATERIALS];
    private final byte[] modes = new byte[palette.length];
    private int count, used;
    private short[] bottoms, tops, ids;
    private byte[] kinds, lights;
    private int[] colors;

    @SuppressWarnings("unchecked")
    private DhGroundObjectRunReader(int cx, int cz, int minY, int maxY, List<DhGroundObjectColumnData>[] columns,
            int[] grass, int[] foliage, int[] water, boolean hasSky, byte[] grassKinds, byte[] foliageKinds) {
        this.columns = columns;
        this.sky = hasSky ? 240 : 0;
        this.minY = minY;
        // Vanilla map colours are position independent. Custom blocks use the complete detached getter instead.
        tints = new DhGroundObjectSnapshot(cx, cz, minY, maxY,
                new PalettedContainer[(Math.floorDiv(maxY - 1, 16) - Math.floorDiv(minY, 16)) + 1],
                grass, foliage, water, null, grassKinds, foliageKinds);
    }

    static DhGroundObjectChunk read(int cx, int cz, int minY, int maxY, long revision,
            List<DhGroundObjectColumnData>[] columns, int[] grass, int[] foliage, int[] water, boolean hasSky,
            byte[] grassKinds, byte[] foliageKinds) {
        var reader = new DhGroundObjectRunReader(cx, cz, minY, maxY, columns, grass, foliage, water,
                hasSky, grassKinds, foliageKinds);
        if (!reader.prepare() || !reader.convert()) {
            return DhGroundObjectCapture.fromColumns(cx, cz, minY, maxY, revision, columns, grass, foliage,
                    water, hasSky, grassKinds, foliageKinds);
        }
        return reader.result(revision);
    }

    private DhGroundObjectChunk result(long revision) {
        int cx = tints.chunkX, cz = tints.chunkZ, maxY = tints.maxY;
        return new DhGroundObjectChunk(cx, cz, minY, maxY, revision, offsets,
                Arrays.copyOf(bottoms, count), Arrays.copyOf(tops, count),
                Arrays.copyOf(colors, count), Arrays.copyOf(kinds, count),
                Arrays.copyOf(palette, used), Arrays.copyOf(modes, used),
                Arrays.copyOf(ids, count), Arrays.copyOf(lights, 6 * count));
    }

    // Revision zero is an ephemeral preview. Never fall through to a dense copy on the game thread.
    static DhGroundObjectChunk preview(int cx, int cz, int minY, int maxY, List<DhGroundObjectColumnData>[] columns,
            int[] grass, int[] foliage, int[] water, byte[] grassKinds, byte[] foliageKinds) {
        var reader = new DhGroundObjectRunReader(cx, cz, minY, maxY, columns, grass, foliage, water,
                true, grassKinds, foliageKinds);
        return reader.prepare() && reader.convert() ? reader.result(0) : null;
    }

    private boolean prepare() {
        int spans = 0;
        for (int col = 0; col < 256; col++) {
            int previous = minY;
            surface[col] = minY;
            var list = columns[col];
            for (int i = 0; i < list.size(); i++) {
                var run = list.get(i);
                if (run.bottom() < previous || run.top() > tints.maxY) return false;
                previous = run.top();
                BlockState state = run.state();
                if (state.isAir()) continue;
                if (++spans > DhGroundObjectChunk.MAX_SPANS) return false;
                surface[col] = previous;
                if (!materials.containsKey(state)) {
                    if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock())
                            .getNamespace().equals("minecraft")) return false;
                    var material = DhGroundObjectCapture.material(tints, state);
                    materials.put(state, material);
                    indices.put(state, new int[8]);
                }
            }
        }
        int cap = Math.min(DhGroundObjectChunk.MAX_SPANS, spans + 512);
        bottoms = new short[cap]; tops = new short[cap]; ids = new short[cap];
        colors = new int[cap]; kinds = new byte[cap]; lights = new byte[cap * 6];
        return true;
    }

    // Low byte contains the incident light. High bits give the next height at which it may change.
    private int sample(int col, int y, boolean outside) {
        if (y < minY) return minY << 8;
        if (!outside) {
            var list = columns[col];
            for (int i = 0; i < list.size(); i++) {
                var run = list.get(i);
                if (y < run.bottom()) return run.bottom() << 8 | (y >= surface[col] ? sky : 0);
                if (y < run.top()) return run.top() << 8 | run.skyLight() << 4 | run.blockLight();
            }
        }
        return y < surface[col] ? surface[col] << 8 : (tints.maxY << 8) | sky;
    }

    private static byte light(int sample, int own) {
        return (byte) ((sample & 240) | Math.max(sample & 15, own));
    }

    private boolean convert() {
        for (int col = 0; col < 256; col++) {
            if ((col & 31) == 0 && Thread.currentThread().isInterrupted())
                throw new java.util.concurrent.CancellationException("Retired DH import");
            int x = col >> 4, z = col & 15;
            var list = columns[col];
            for (int i = 0; i < list.size(); i++) {
                var run = list.get(i);
                if (run.state().isAir()) continue;
                var material = materials.get(run.state());
                if (material.kind() == 0) continue;
                int tint = tints.tintKind(material.tint(), x, z);
                int[] variants = indices.get(run.state());
                if (variants[tint] == 0) {
                    if (used == palette.length) return false;
                    palette[used] = material.state();
                    modes[used] = (byte) tint;
                    variants[tint] = ++used;
                }
                int own = Math.max(run.blockLight(), run.state().getLightEmission());
                for (int lo = run.bottom(); lo < run.top();) {
                    if (count == colors.length || count - offsets[col] == DhGroundObjectChunk.MAX_COLUMN_SPANS) return false;
                    int west = sample(x == 0 ? col : col - 16, lo, x == 0);
                    int east = sample(x == 15 ? col : col + 16, lo, x == 15);
                    int north = sample(z == 0 ? col : col - 1, lo, z == 0);
                    int south = sample(z == 15 ? col : col + 1, lo, z == 15);
                    int hi = Math.min(run.top(), Math.min(Math.min(west, east), Math.min(north, south)) >> 8);
                    if (hi <= lo) return false;
                    int base = count * 6;
                    lights[base] = light(west, own);
                    lights[base + 1] = light(east, own);
                    lights[base + 2] = light(sample(col, lo - 1, false), own);
                    lights[base + 3] = light(sample(col, hi, false), own);
                    lights[base + 4] = light(north, own);
                    lights[base + 5] = light(south, own);
                    colors[count] = tints.tint(material.tint(), x, z, material.rgb()) & 0xffffff;
                    kinds[count] = (byte) material.kind();
                    ids[count] = (short) (variants[tint] - 1);
                    bottoms[count] = (short) lo; tops[count++] = (short) hi;
                    lo = hi;
                }
            }
            offsets[col + 1] = count;
        }
        return count > 0;
    }
}
