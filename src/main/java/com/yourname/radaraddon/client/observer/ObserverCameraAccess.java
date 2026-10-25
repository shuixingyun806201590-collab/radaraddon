package com.yourname.radaraddon.client.observer;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import java.lang.reflect.Method;

/** Resolve the production SRG name once; failure is surfaced to the controller, never silently ignored. */
final class ObserverCameraAccess {
    private static Method position;
    private static boolean attempted;
    private ObserverCameraAccess() {}
    static void position(Camera camera, Vec3 at) throws ReflectiveOperationException {
        if (!attempted) {
            attempted = true;
            position = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90584_", double.class, double.class, double.class);
        }
        if (position == null) throw new NoSuchMethodException("Camera.setPosition");
        position.invoke(camera, at.x, at.y, at.z);
    }
}
