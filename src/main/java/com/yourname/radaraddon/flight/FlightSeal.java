package com.yourname.radaraddon.flight;

import java.lang.invoke.MethodHandles;
import com.yourname.radaraddon.seal.SealLoad;

/** Loads the sealed flight integral into this package. */
public final class FlightSeal {
    static final Class<?> WORK;

    static {
        WORK = load(
                "com.yourname.radaraddon.flight.FlightKernelWork",
                "/assets/radaraddon/seal/f.dat");
    }

    private FlightSeal() {}

    private static Class<?> load(String name, String resource) {
        try {
            return Class.forName(name, true, FlightSeal.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            try {
                return MethodHandles.lookup().defineClass(SealLoad.open(resource));
            } catch (IllegalAccessException denied) {
                throw new ExceptionInInitializerError(denied);
            }
        }
    }
}
