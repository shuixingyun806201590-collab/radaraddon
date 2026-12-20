package com.yourname.radaraddon.sensor;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import com.yourname.radaraddon.seal.SealLoad;

/**
 * Radar entry. The equation lives in {@link RadarKernelWork}.
 */
public final class RadarKernel {
    /** Search / RWS: knife-edge still yields a weak echo until this. */
    public static final float DETECT_MIN = 0.16f;
    /** STT / pitbull / fire-control: cleaner LOS than search. */
    public static final float LOCK_MIN = 0.34f;

    private static final Class<?> WORK = RadarSeal.WORK;
    private static final MethodHandle QUERY = mh("query", RadarFrame.class, SensorSnapshot.class, RadarQuery.class);
    private static final MethodHandle JAM = mh(
            "jamVerdict", RadarJamVerdict.class, SensorJamSource[].class, RadarQuery.class);
    private static final MethodHandle RIDGE_SCALE = mh("ridgeScale", float.class, double.class);
    private static final MethodHandle RIDGE_CLARITY = mh(
            "ridgeClarity", float.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class, double.class);
    private static final MethodHandle UNAMB = mh("unambRange", float.class, double.class);
    private static final MethodHandle MULTIPATH = mh("multipathNullRange", float.class, RadarQuery.class, double.class);
    private static final MethodHandle SEA = mh(
            "seaMultipath", double.class, SensorSnapshot.class, RadarQuery.class,
            double.class, double.class, double.class, double.class, double.class);
    private static final MethodHandle FIRST3 = mh(
            "firstReturn", float.class, SensorSnapshot.class, RadarQuery.class, double.class);
    private static final MethodHandle FIRST4 = mh(
            "firstReturn", float.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class);
    private static final MethodHandle PEAK = mh(
            "ridgePeak", float[].class, SensorSnapshot.class, RadarQuery.class, double.class, double.class, double.class);
    private static final MethodHandle EXCESS = mh(
            "ridgeExcess", float.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class, double.class);
    private static final MethodHandle BLOCKS = mh(
            "terrainBlocks", boolean.class, SensorSnapshot.class, RadarQuery.class, double.class, double.class, double.class);
    private static final MethodHandle BLOCKS_GRID = mh(
            "terrainBlocks", boolean.class, SensorHeightGrid.class, RadarQuery.class, double.class, double.class, double.class);
    private static final MethodHandle SAMPLE = mh("sampleEcho", float.class, EchoVolume.class, int.class);

    private RadarKernel() {}

    public static RadarFrame query(SensorSnapshot snap, RadarQuery q) {
        if(snap!=null && q!=null)snap=snap.at(q.ox,q.oy,q.oz);
        long t0 = System.nanoTime();
        try {
            RadarFrame frame = (RadarFrame) QUERY.invokeExact(snap, q);
            if (q != null && q.mode != null && frame != null && frame.quality != null) {
                SensorQuality u = frame.quality;
                RadarKernelStats.record(System.nanoTime() - t0, u.raysUsed, u.stepsUsed, u.stepBudget,
                        q.mode.ordinal(), u.budgetExhausted);
            }
            return frame;
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static RadarJamVerdict jamVerdict(SensorJamSource[] jams, RadarQuery q) {
        try {
            return (RadarJamVerdict) JAM.invokeExact(jams, q);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float ridgeScale(double lambda) {
        try {
            return (float) RIDGE_SCALE.invokeExact(lambda);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float ridgeClarity(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        try {
            return (float) RIDGE_CLARITY.invokeExact(snap, q, tx, ty, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float unambRange(double prfHz) {
        try {
            return (float) UNAMB.invokeExact(prfHz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float multipathNullRange(RadarQuery q, double tgtH) {
        try {
            return (float) MULTIPATH.invokeExact(q, tgtH);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static double seaMultipath(SensorSnapshot snap, RadarQuery q,
                                      double r, double tx, double ty, double tz, double elDeg) {
        try {
            return (double) SEA.invokeExact(snap, q, r, tx, ty, tz, elDeg);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float firstReturn(SensorSnapshot snap, RadarQuery q, double azDeg) {
        try {
            return (float) FIRST3.invokeExact(snap, q, azDeg);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float firstReturn(SensorSnapshot snap, RadarQuery q, double azDeg, double elDeg) {
        try {
            return (float) FIRST4.invokeExact(snap, q, azDeg, elDeg);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float[] ridgePeak(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        try {
            return (float[]) PEAK.invokeExact(snap, q, tx, ty, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float ridgeExcess(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        try {
            return (float) EXCESS.invokeExact(snap, q, tx, ty, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    static boolean terrainBlocks(SensorSnapshot snap, RadarQuery q, double tx, double ty, double tz) {
        try {
            return (boolean) BLOCKS.invokeExact(snap, q, tx, ty, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    static boolean terrainBlocks(SensorHeightGrid g, RadarQuery q, double tx, double ty, double tz) {
        try {
            return (boolean) BLOCKS_GRID.invokeExact(g, q, tx, ty, tz);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static float sampleEcho(EchoVolume vol, int index) {
        try {
            return (float) SAMPLE.invokeExact(vol, index);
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
