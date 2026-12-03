package com.yourname.radaraddon.weather;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** Same immutable periodic volume for CPU weather and GPU clouds. No world/chunk reads. */
public final class WeatherNoise {
    public static final int SIDE = 32, BYTE_COUNT = SIDE * SIDE * SIDE * 4;
    private static final byte[] DATA = create();
    private WeatherNoise() {}
    private static byte[] create() {
        byte[] result = new byte[BYTE_COUNT];
        int random = 0x61c88647;
        for (int i = 0; i < result.length; i++) {
            random ^= random << 13; random ^= random >>> 17; random ^= random << 5;
            result[i] = (byte)(random >>> 24);
        }
        return result;
    }
    public static void upload(ByteBuffer target) { target.put(DATA); }
    /** Exact binary values survive RGBA16F conversion identically on CPU/GPU.
     * RGBA8 filtering quantizes intermediate interpolation on some drivers. */
    public static void upload(FloatBuffer target) {
        for (byte value : DATA) target.put(normalized(value & 255));
    }
    private static float normalized(int value) { return ((value * 1024 + 127) / 255) / 1024.0f; }
    private static double at(int x, int y, int z, int channel) {
        return normalized(DATA[(((z & 31) * SIDE + (y & 31)) * SIDE + (x & 31)) * 4 + channel] & 255);
    }
    private static double mix(double a, double b, double t) { return a + (b - a) * t; }
    private static double smooth(double t) { return t * t * (3 - 2 * t); }
    /** Reproduces smoothNoise: cubic-remapped GL_LINEAR at level zero, GL_REPEAT. */
    public static double channel(double x, double y, double z, int channel) {
        if (channel < 0 || channel > 3 || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            throw new IllegalArgumentException("Invalid noise coordinate/channel");
        x = (x - Math.floor(x)) * SIDE - 0.5;
        y = (y - Math.floor(y)) * SIDE - 0.5;
        z = (z - Math.floor(z)) * SIDE - 0.5;
        int ix = (int)Math.floor(x), iy = (int)Math.floor(y), iz = (int)Math.floor(z);
        double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
        double lower = mix(mix(at(ix,iy,iz,channel), at(ix+1,iy,iz,channel),fx),
                mix(at(ix,iy+1,iz,channel), at(ix+1,iy+1,iz,channel),fx),fy);
        double upper = mix(mix(at(ix,iy,iz+1,channel), at(ix+1,iy,iz+1,channel),fx),
                mix(at(ix,iy+1,iz+1,channel), at(ix+1,iy+1,iz+1,channel),fx),fy);
        return mix(lower, upper, fz);
    }
}
