package com.yourname.radaraddon.dhground.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import com.yourname.radaraddon.RadarAddonMod;

/** DH configured radius is a hard upper bound, never proof that terrain exists inside it. */
final class DhGroundDhRange {
    private static Field radius;
    private static Method get;
    private static boolean warned;
    private DhGroundDhRange() {}
    static float blocks() {
        try {
            if (radius == null) radius = Class.forName(
                "com.seibel.distanthorizons.core.config.Config$Client$Advanced$Graphics$Quality")
                .getField("lodChunkRenderDistanceRadius");
            Object entry = radius.get(null);
            if (get == null) get = entry.getClass().getMethod("get");
            int chunks = ((Number)get.invoke(entry)).intValue();
            if (chunks < 1 || chunks > 65536) throw new IllegalStateException("Invalid DH radius");
            return chunks * 16f;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            if (!warned) RadarAddonMod.LOGGER.warn("[DhGround] DH configured radius unavailable; suppress no distant mesh by guessed coverage", ex);
            warned = true;
            return 0f;
        }
    }
}
