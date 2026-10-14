package com.yourname.radaraddon.client;

import net.minecraft.world.entity.Entity;

/**
 * The entity a warhead view is looking out of; it is not drawn in that view. Set only around a capture or while
 * the full-screen warhead camera rides it. Top-level: read from a render mixin.
 */
public final class SeekerViewHide {
    private static int capturing = -1;
    private static int riding = -1;

    private SeekerViewHide() {}

    public static void beginCapture(Entity e) { capturing = e == null ? -1 : e.getId(); }
    public static void endCapture() { capturing = -1; }
    public static void ride(int entityId) { riding = entityId; }

    public static boolean hides(Entity e) {
        if (e == null) return false;
        int id = e.getId();
        return id == capturing || id == riding && MissileChaseCamController.isActive();
    }
}
