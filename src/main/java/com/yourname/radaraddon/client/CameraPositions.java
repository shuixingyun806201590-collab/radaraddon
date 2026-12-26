package com.yourname.radaraddon.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Method;

/**
 * Camera.setPosition(DDD) for detached cameras (observer, weapon camera). SRG m_90584_: VS 2.3 has no setPositionVS and
 * the plain "setPosition" name only exists in dev. Resolved once; a missing method is reported to the caller every time
 * instead of being silently skipped.
 */
public final class CameraPositions {
    private static Method method;
    private static RuntimeException failure;
    private static boolean resolved;

    private CameraPositions() {}

    /** Fast path for the director. Camera.setPosition is widened by the mod's access transformer. */
    public static void setDirector(Camera camera, Vec3 at) {
        camera.setPosition(at.x, at.y, at.z);
    }

    public static void set(Camera camera, Vec3 at) throws ReflectiveOperationException {
        if (!resolved) {
            resolved = true;
            try {
                method = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90584_", double.class, double.class, double.class);
            } catch (RuntimeException e) {
                failure = e;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Camera] Camera.setPosition (m_90584_) not found", e);
            }
        }
        if (method == null) {
            NoSuchMethodException missing = new NoSuchMethodException("Camera.setPosition (m_90584_)");
            if (failure != null) missing.initCause(failure);
            throw missing;
        }
        method.invoke(camera, at.x, at.y, at.z);
    }
}
