package com.yourname.radaraddon.sensor;

import java.lang.invoke.MethodHandles;
import com.yourname.radaraddon.seal.SealLoad;

/** Loads the sealed radar equation into this package. */
public final class RadarSeal {
    static final Class<?> WORK;

    static {
        WORK = load(
                "com.yourname.radaraddon.sensor.RadarKernelWork",
                "/assets/radaraddon/seal/r.dat");
    }

    private RadarSeal() {}

    private static Class<?> load(String name, String resource) {
        try {
            return Class.forName(name, true, RadarSeal.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            try {
                Class<?> loaded = MethodHandles.lookup().defineClass(SealLoad.open(resource));
                System.out.println("Early Warning sealed kernel r key=" + SealLoad.fingerprint());
                return loaded;
            } catch (IllegalAccessException denied) {
                throw new ExceptionInInitializerError(denied);
            }
        }
    }
}
