package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;
import net.minecraft.world.level.Level;

/** Visual broken belt only. Column entries never own chunks and use exact integer scan intervals. */
public final class TrackFloorCache implements WheelHeightProbe, AutoCloseable {
    private static final int N = 256;
    private final long[] keys = new long[N];
    private final int[] upper = new int[N], lower = new int[N];
    private final double[] values = new double[N];
    private final boolean[] valid = new boolean[N];
    private final double[] origin = new double[9];
    private Level world;
    private WheelLevelProbe probe;
    private long start;

    void begin(Level level, double[] pose, boolean far) {
        long now = level.getGameTime();
        boolean refresh = level != world || now < start || now - start >= (far ? 6 : 4);
        for (int i = 0; !refresh && i < 9; i++)
            refresh = Math.abs(origin[i] - pose[i]) > (i < 3 ? 0.02 : 0.001);
        if (refresh) {
            if (world != level) probe = new WheelLevelProbe(level);
            world = level;
            start = now;
            System.arraycopy(pose, 0, origin, 0, 9);
            Arrays.fill(valid, false);
        }
    }

    @Override
    public double top(double x, double z, double yTop, double yBottom) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        var chunk = probe.batchChunk(bx, bz);
        if (chunk == null) return Double.NaN;
        int high = (int) Math.floor(yTop), low = Math.max(world.getMinBuildHeight(), (int) Math.floor(yBottom));
        int i = ((bx * 31) + bz) & (N - 1);
        long key = ((long) bx << 32) | (bz & 0xffffffffL);
        if (valid[i] && keys[i] == key && upper[i] == high && lower[i] == low) return values[i];
        double result = probe.scan(chunk, bx, bz, high, low);
        valid[i] = true;
        keys[i] = key;
        upper[i] = high;
        lower[i] = low;
        return values[i] = result;
    }

    @Override
    public void close() {
        probe.endBatch();
    }
}
