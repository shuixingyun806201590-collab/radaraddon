package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;

/** Exact current rider/deck association. World AABB proximity is not evidence of being aboard. */
final class VsEntityShip {
    private VsEntityShip() {}

    static Object of(Entity entity) {
        if (entity == null || !VsPhysics.isLiveLevel(entity.level())) return null;
        // Seats can live in the shipyard while their riders are in world coordinates.
        for (Entity at = entity; at != null; at = at.getVehicle()) {
            Object ship = VsPhysics.shipAt(entity.level(), at.blockPosition());
            if (valid(entity, ship)) return ship;
        }
        Class<?> api = ReflectCache.classVia(VsEntityShip.class, "org.valkyrienskies.mod.common.VSGameUtilsKt");
        Object mounted = invoke(ReflectCache.publicMethod(api, "getShipMountedTo", Entity.class), null, entity);
        if (valid(entity, mounted)) return mounted;
        // Deck contact is current only. Never use VS's lingering drag memory after the player jumps off.
        if (!entity.onGround()) return null;
        // look the getter up on VS's own interface, never on entity.getClass(): resolving every public method of ServerPlayer on a
        // dedicated server loads the signatures of other mods' mixin methods, one of which names ClientLevel (user 11-06 kick loop)
        Class<?> provider = ReflectCache.classVia(VsEntityShip.class, "org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider");
        if (provider != null && !provider.isInstance(entity)) return null;
        // fallback only if VS renamed the interface; publicMethod now swallows the dist error (cached as absent)
        Object drag = invoke(ReflectCache.publicMethod(provider != null ? provider : entity.getClass(), "getDraggingInformation"), entity);
        if (drag == null) return null;
        Object age = invoke(ReflectCache.publicMethod(drag.getClass(), "getTicksSinceStoodOnShip"), drag);
        if (!(age instanceof Number n) || n.intValue() != 0) return null;
        Object id = invoke(ReflectCache.publicMethod(drag.getClass(), "getLastShipStoodOn"), drag);
        if (!(id instanceof Number number) || number.longValue() <= 0) return null;
        Object ship = VsPhysics.loadedShipById(entity.level(), number.longValue());
        return valid(entity, ship) ? ship : null;
    }

    private static boolean valid(Entity entity, Object ship) {
        return ship != null && VsPhysics.shipId(ship) > 0 && !VsPhysics.knownElsewhere(entity.level(), ship);
    }

    private static Object invoke(Method method, Object receiver, Object... args) {
        if (method == null) return null;
        try { return method.invoke(receiver, args); }
        catch (ReflectiveOperationException | RuntimeException unavailable) { return null; }
    }
}
