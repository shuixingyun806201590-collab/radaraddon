package com.yourname.radaraddon.compat.ia;

import net.minecraftforge.fml.ModList;

/** Immersive Aircraft / Warfare Wings 软依赖门控 */
public final class IaSoftCompat {

    public static final String IA_MOD = "immersive_aircraft";
    public static final String WW_MOD = "warfare_wings";

    private IaSoftCompat() {}

    public static boolean isImmersivePresent() {
        return ModList.get().isLoaded(IA_MOD);
    }

    public static boolean isWarfareWingsPresent() {
        return ModList.get().isLoaded(WW_MOD);
    }
}
