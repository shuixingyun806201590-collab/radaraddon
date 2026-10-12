package com.yourname.radaraddon.network;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Dedicated-server safe: reflect into client hooks without packet constant-pool client refs. */
public final class SafeClientDispatch {

    private static final Logger LOGGER = LogManager.getLogger();
    public static final String HOOKS = "com.yourname.radaraddon.client.ClientPacketHooks";

    private SafeClientDispatch() {}

    public static void run(String method, Class<?> argType, Object arg) {
        run(HOOKS, method, argType, arg);
    }

    public static void run(String hooksClass, String method, Class<?> argType, Object arg) {
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        try {
            Class.forName(hooksClass).getMethod(method, argType).invoke(null, arg);
        } catch (Throwable t) {
            LOGGER.error("[RadarAddon] Client hook {}.{} failed", hooksClass, method, t);
        }
    }
}
