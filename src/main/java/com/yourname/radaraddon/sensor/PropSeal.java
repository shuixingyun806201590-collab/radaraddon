package com.yourname.radaraddon.sensor;

import java.lang.invoke.MethodHandles;
import com.yourname.radaraddon.seal.SealLoad;

/** Loads the sealed propagation channel into this package. */
public final class PropSeal {
    static final Class<?> WORK;

    static {
        WORK = load(
                "com.yourname.radaraddon.sensor.PropagationChannelWork",
                "/assets/radaraddon/seal/p.dat");
    }

    private PropSeal() {}

    private static Class<?> load(String name, String resource) {
        try {
            return Class.forName(name, true, PropSeal.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            try {
                Class<?> loaded = MethodHandles.lookup().defineClass(SealLoad.open(resource));
                System.out.println("Early Warning sealed kernel p key=" + SealLoad.fingerprint());
                return loaded;
            } catch (IllegalAccessException denied) {
                throw new ExceptionInInitializerError(denied);
            }
        }
    }
}
