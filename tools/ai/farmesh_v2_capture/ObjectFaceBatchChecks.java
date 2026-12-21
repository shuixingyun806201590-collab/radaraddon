package com.yourname.radaraddon.dhground.client;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CancellationException;

/** Compare emitted rectangles against individual cells, including holes, AO and duplicate inputs. */
public final class ObjectFaceBatchChecks implements DhGroundObjectFaceSink {
    private record Surface(int axis, int plane, int bottom, int top, int rgb, int kind, int light, int ao) {}
    private final Map<Surface, BitSet> expected = new HashMap<>();
    private final int width, step;
    private final DhGroundObjectFaceBatch batch;
    private int count;

    private ObjectFaceBatchChecks(int step) {
        this.step = step;
        width = step == 1 ? 64 : 256 / step;
        batch = new DhGroundObjectFaceBatch(width, step, () -> false);
    }

    private void add(int axis, int u, int v, int material) {
        boolean horizontal = axis == 2 || axis == 3;
        int plane = material & 7;
        int bottom = horizontal ? 0 : v - 32, top = horizontal ? 0 : bottom + 3;
        int rgb = material >>> 3, kind = material & 3, light = material >>> 1 & 15, ao = material & 15;
        var surface = new Surface(axis, plane, bottom, top, rgb, kind, light, ao);
        expected.computeIfAbsent(surface, k -> new BitSet()).set(horizontal ? u * width + v : u);
        batch.face(axis, plane, u, horizontal ? v : bottom, horizontal ? v + 1 : top, rgb, kind, light, ao);
    }

    @Override public void quad(int axis, int plane, int u, int v, int end, int top, int rgb, int kind) {
        throw new AssertionError("lost lighting");
    }

    @Override public void quadLit(int axis, int plane, int u, int v, int end, int top, int rgb, int kind, int light, int ao) {
        boolean horizontal = axis == 2 || axis == 3;
        var key = new Surface(axis, plane, horizontal ? 0 : v, horizontal ? 0 : top, rgb, kind, light, ao);
        var bits = expected.get(key);
        if (bits == null || u % step != 0 || end % step != 0 || u >= end || v >= top ||
                (horizontal && (v % step != 0 || top % step != 0 || v < 0 || top > step * width)) ||
                u < 0 || end > step * width) throw new AssertionError(key);
        for (int x = u / step; x < end / step; x++) {
            for (int z = horizontal ? v / step : 0; z < (horizontal ? top / step : 1); z++) {
                int index = horizontal ? x * width + z : x;
                if (!bits.get(index)) throw new AssertionError("extra or duplicate cell " + index);
                bits.clear(index);
            }
        }
        count++;
    }

    private void run() {
        Random random = new Random(827 + step);
        for (int u = width - 1; u >= 0; u--)
            for (int v = width - 1; v >= 0; v--) add(3, u, v, 1024);
        for (int i = 0; i < 30000; i++) {
            int axis = random.nextInt(6), u = random.nextInt(width), v = random.nextInt(width);
            int material = random.nextInt(4) == 0 ? random.nextInt(1024) : 0;
            add(axis, u, v, material);
            if ((i & 1) == 0) add(axis, u, v, material);
        }
        batch.emit(this);
        if (expected.values().stream().anyMatch(b -> !b.isEmpty())) throw new AssertionError("missing cells");
        int before = count;
        batch.emit(this);
        if (count != before) throw new AssertionError("stale grid");
    }

    public static void main(String[] args) {
        int quads = 0;
        for (int step : new int[]{1, 8, 16, 32, 64, 128, 256}) {
            ObjectFaceBatchChecks test = new ObjectFaceBatchChecks(step);
            test.run();
            quads += test.count;
        }
        var key = new DhGroundObjectFaceKey(0, 1, 2, 3, 4, 5, 6, 7);
        try {
            key.set(0, 0, 0, 0, 0, 0, 0, 0);
            throw new AssertionError("registered key changed");
        } catch (IllegalStateException expected) { }
        var cancelled = new DhGroundObjectFaceBatch(64, 1, () -> true);
        cancelled.face(2, 0, 63, 63, 64, 0, 0, 0, 0);
        try {
            cancelled.emit((a,b,c,d,e,f,g,h) -> { throw new AssertionError("cancel ignored"); });
            throw new AssertionError("missing cancellation");
        } catch (CancellationException expected) { }
        System.out.println("FACE_BATCH_PASS steps=7 rectangles=" + quads);
    }
}
