package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * VS's {@code VSGameUtilsKt.getShipMountedTo(Entity)} without Class.getMethod. getMethod / getMethods / getDeclaredMethods
 * resolve the types of every method of the class, and VSGameUtilsKt also declares ClientLevel overloads: on a dedicated server
 * that throws RuntimeDistCleaner's "invalid dist DEDICATED_SERVER" (user 11-06: a kick loop for a player holding the MANPADS, then
 * a server crash from an IR missile's scene scan, both through VsEntityShip). MethodHandles.findStatic resolves just the one
 * method. Its return type is tried among VS's ship types; none found = null forever (logged once). Thread-safe. Top-level.
 */
public final class VsMountedShip {
    private static volatile MethodHandle handle;
    private static volatile boolean tried;
    private static final String[] RETURNS = {
            "org.valkyrienskies.core.api.ships.Ship",
            "org.valkyrienskies.core.api.ships.LoadedShip",
            "org.valkyrienskies.core.api.ships.ServerShip",
            "org.valkyrienskies.core.api.ships.ClientShip",
            "java.lang.Object"};

    private VsMountedShip() {}

    /** The ship the entity rides (a VS seat, possibly in the shipyard), or null (none, or VS has no such function). */
    @Nullable
    public static Object of(@Nullable Entity entity) {
        if (entity == null) return null;
        MethodHandle h = handle();
        if (h == null) return null;
        try {
            return (Object) h.invoke(entity);
        } catch (Throwable unavailable) {
            return null;
        }
    }

    private static MethodHandle handle() {
        if (tried) return handle;
        synchronized (VsMountedShip.class) {
            if (tried) return handle;
            ClassLoader cl = VsMountedShip.class.getClassLoader();
            try {
                Class<?> kt = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt", true, cl);
                for (String name : RETURNS) {
                    try {
                        Class<?> ret = Class.forName(name, false, cl);
                        handle = MethodHandles.publicLookup().findStatic(kt, "getShipMountedTo", MethodType.methodType(ret, Entity.class));
                        break;
                    } catch (Throwable next) {
                        // not this return type
                    }
                }
            } catch (Throwable noVs) {
                handle = null;
            }
            tried = true;
            if (handle == null) RadarAddonMod.LOGGER.warn("[VS2Reflect] VSGameUtilsKt.getShipMountedTo not found: riders are matched by position only");
            return handle;
        }
    }
}
