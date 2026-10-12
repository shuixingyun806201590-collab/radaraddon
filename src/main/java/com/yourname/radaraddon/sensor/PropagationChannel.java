package com.yourname.radaraddon.sensor;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import com.yourname.radaraddon.seal.SealLoad;

/** Propagation entry. The channel model lives in {@link PropagationChannelWork}. */
public final class PropagationChannel {
    /** Blocks per equivalent rain-km. X thunderstorm ~20 dB at 800 m. */
    public static final double ATTEN_KM_COMP = 200.0;
    /** Effective earth radius (blocks) for k-factor sag. */
    public static final double EARTH_R = 1.8e5;
    /** Stretch Fresnel ν so Minecraft ridges match existing DETECT_MIN feel. */
    public static final double FRESNEL_COMP = 18.0;

    private static final Class<?> WORK = PropSeal.WORK;
    private static final MethodHandle CLIMATE = mh("climate", EmClimateSlice.class, SensorSnapshot.class);
    private static final MethodHandle K_FACTOR = mh("kFactor", double.class, SensorSnapshot.class);
    private static final MethodHandle RAIN = mh("rainMul", double.class, SensorSnapshot.class, RadarQuery.class, double.class);
    private static final MethodHandle FOG = mh("fogMul", double.class, SensorSnapshot.class, RadarQuery.class, double.class);
    private static final MethodHandle LIGHTNING = mh(
            "lightningThreshMul", double.class, SensorSnapshot.class, RadarQuery.class);
    private static final MethodHandle DUCT = mh(
            "ductSnrMul", double.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class);
    private static final MethodHandle SKIP = mh("skipMul", double.class, SensorSnapshot.class, double.class);
    private static final MethodHandle FRESNEL = mh(
            "fresnel", float.class, SensorSnapshot.class, RadarQuery.class, float.class, double.class, double.class);
    private static final MethodHandle SAG = mh("raySag", double.class, SensorSnapshot.class, double.class);
    private static final MethodHandle GAMMA = mh("seaGamma", double.class, SensorSnapshot.class);
    private static final MethodHandle CLUTTER = mh(
            "clutterPower", float.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class, boolean.class);
    private static final MethodHandle MTI = mh(
            "mtiMul", double.class, SensorSnapshot.class, RadarQuery.class,
            double.class, double.class, double.class, double.class, double.class, double.class, boolean.class);
    private static final MethodHandle BAND = mh("bandGhz", double.class, double.class);

    private PropagationChannel() {}

    public static EmClimateSlice climate(SensorSnapshot snap) {
        try {
            return (EmClimateSlice) CLIMATE.invokeExact(snap);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double kFactor(SensorSnapshot snap) {
        try {
            return (double) K_FACTOR.invokeExact(snap);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double rainMul(SensorSnapshot snap, RadarQuery q, double rangeM) {
        try {
            return (double) RAIN.invokeExact(snap, q, rangeM);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double fogMul(SensorSnapshot snap, RadarQuery q, double rangeM) {
        try {
            return (double) FOG.invokeExact(snap, q, rangeM);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double lightningThreshMul(SensorSnapshot snap, RadarQuery q) {
        try {
            return (double) LIGHTNING.invokeExact(snap, q);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double ductSnrMul(SensorSnapshot snap, RadarQuery q, double ty, double rangeM) {
        try {
            return (double) DUCT.invokeExact(snap, q, ty, rangeM);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double skipMul(SensorSnapshot snap, double rangeM) {
        try {
            return (double) SKIP.invokeExact(snap, rangeM);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float fresnel(SensorSnapshot snap, RadarQuery q, float excess, double tx, double tz) {
        try {
            return (float) FRESNEL.invokeExact(snap, q, excess, tx, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double raySag(SensorSnapshot snap, double horiz) {
        try {
            return (double) SAG.invokeExact(snap, horiz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double seaGamma(SensorSnapshot snap) {
        try {
            return (double) GAMMA.invokeExact(snap);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float clutterPower(SensorSnapshot snap, RadarQuery q, double hitR, double elDeg, boolean lookDown) {
        try {
            return (float) CLUTTER.invokeExact(snap, q, hitR, elDeg, lookDown);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double mtiMul(SensorSnapshot snap, RadarQuery q, double vx, double vy, double vz,
                               double dx, double dy, double dz, boolean lookDownCell) {
        try {
            return (double) MTI.invokeExact(snap, q, vx, vy, vz, dx, dy, dz, lookDownCell);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double bandGhz(double lambda) {
        try {
            return (double) BAND.invokeExact(lambda);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    private static MethodHandle mh(String name, Class<?> ret, Class<?>... params) {
        try {
            return MethodHandles.lookup().findStatic(WORK, name, MethodType.methodType(ret, params));
        } catch (NoSuchMethodException | IllegalAccessException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}
