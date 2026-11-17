package com.yourname.radaraddon.hullwalk.mc;

import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;

/**
 * Shared hull walking (CREW-P1b card 3.15; TK-019 fact 1b): tell VS that {@code e} is standing on a ship right now, so its
 * EntityDragger carries it with that ship from this tick on. Needed after a mob stands up from a seat or ends a scripted move
 * (noPhysics) on a hull: VS only learns "stood on ship" from a real ground contact, and without it a standing mob slides off a
 * moving hull (PA-0 G1). The opposite of {@code VsPhysics.clearShipDrag} - which this class never calls (TK-019 invariant 5).
 * Reflection on VS's own interface only (never on the entity's class: dedicated-server class loading, see VsEntityShip).
 * False without VS / API change (logged once). Top-level.
 */
public final class HullDrag {
    private HullDrag() {}

    private static Method info, setShip, setTicks, setMounted;
    private static boolean tried, ok;

    public static boolean markOnShip(Entity e, long shipId) {
        if (e == null || shipId <= 0) return false;
        if (!tried) {
            tried = true;
            try {
                ClassLoader cl = HullDrag.class.getClassLoader();
                Class<?> prov = Class.forName("org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider", false, cl);
                info = prov.getMethod("getDraggingInformation");
                Class<?> t = info.getReturnType();
                setShip = t.getMethod("setLastShipStoodOn", Long.class);
                setTicks = t.getMethod("setTicksSinceStoodOnShip", int.class);
                try {
                    setMounted = t.getMethod("setMountedToEntity", boolean.class);
                } catch (NoSuchMethodException ignored) {
                    setMounted = null;
                }
                ok = true;
            } catch (ClassNotFoundException ex) {
                ok = false;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                ok = false;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[hullwalk] VS entity dragging API not found; mobs standing up on a moving hull may slide", ex);
            }
        }
        if (!ok || !info.getDeclaringClass().isInstance(e)) return false;
        try {
            Object d = info.invoke(e);
            if (d == null) return false;
            setShip.invoke(d, shipId);
            setTicks.invoke(d, 0);
            if (setMounted != null) setMounted.invoke(d, false);
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            ok = false;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[hullwalk] marking a mob as standing on ship {} failed", shipId, ex);
            return false;
        }
    }
}
