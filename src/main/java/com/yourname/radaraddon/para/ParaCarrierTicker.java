package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PA-1 (card 3.1, 3.2-6, K1 / K4 / N1): server-tick registry of carriers. Driven by the server tick, not the carrier's own tick
 * (a deleted ship's shipyard chunk stops ticking entities - CREW-P1 container spike 11-17). Each tick END: remember each carrier's
 * world point; a carrier no boarding order drove for {@link CrewRules#SHIP_GONE_GRACE_TICKS} (VS load grace, N1) is an orphan -
 * its rider is set down at a world point and the carrier goes; an empty carrier goes. An entry whose entity was removed or
 * unloaded is just dropped (chunk unload touches no entity, N1). Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class ParaCarrierTicker {
    private ParaCarrierTicker() {}

    private static final Map<UUID, ParaCarrierEntity> CARRIERS = new LinkedHashMap<>();

    static synchronized void add(ParaCarrierEntity c) {
        CARRIERS.put(c.getUUID(), c);
    }

    public static synchronized List<ParaCarrierEntity> all() {
        return new ArrayList<>(CARRIERS.values());
    }

    public static synchronized int size() {
        return CARRIERS.size();
    }

    /** Move a carrier (shipyard position) for this tick and mark it driven; call at server tick END. */
    public static void move(ParaCarrierEntity c, Vec3 shipyardFeet, byte action, long now) {
        c.setPos(shipyardFeet.x, shipyardFeet.y, shipyardFeet.z);
        c.setAction(action);
        c.drivenAt(now);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        for (ParaCarrierEntity c : all()) {
            if (c.isRemoved()) {
                synchronized (ParaCarrierTicker.class) {
                    CARRIERS.remove(c.getUUID());
                }
                continue;
            }
            if (!(c.level() instanceof ServerLevel level)) continue;
            long now = level.getGameTime();
            if (c.firstSeen < 0) c.firstSeen = now;
            c.rememberWorld(c.landing());
            if (c.getPassengers().isEmpty()) {
                if (now - Math.max(c.firstSeen, c.lastDriven) > 20) c.discard();
                continue;
            }
            // code review 8.7 R3: an orphan goes the 3.2-6 way (back into a free troop seat of its ship, else off at the nearest
            // entry's outside station, else its world point); kept while no world point is known at all
            if (now - Math.max(c.firstSeen, c.lastDriven) > CrewRules.SHIP_GONE_GRACE_TICKS) ParaBoarding.orphan(level, c, now);
        }
    }

    /**
     * Set the riders down at the carrier's world point (K4: its current one, else ParaLastWorld) and remove it. With no world
     * point known the carrier and its riders are kept (code review 8.7 R3: never left on foot in shipyard coordinates) and
     * the orphan check tries again; returns whether it was released.
     */
    public static boolean release(ParaCarrierEntity c, String why) {
        boolean all = true;
        for (Entity rider : new ArrayList<>(c.getPassengers())) if (!setDown(c, rider, why)) all = false;
        if (all) c.discard();
        return all;
    }

    /** One rider off at the carrier's world point; false (still riding) when none is known. */
    static boolean setDown(ParaCarrierEntity c, Entity rider, String why) {
        Vec3 land = c.landing();
        if (land == null) {
            long now = c.level().getGameTime();
            if (now - c.keptLogAt >= 200) {
                c.keptLogAt = now;
                log("carrier %s keeps %s: no world point known yet (%s)", c.getStringUUID(), rider.getStringUUID(), why);
            }
            return false;
        }
        rider.stopRiding();
        if (!ParaRules.inWorld(rider.getX(), rider.getZ())) rider.teleportTo(land.x, land.y, land.z);
        log("carrier %s released %s at (%.1f, %.1f, %.1f): %s", c.getStringUUID(), rider.getStringUUID(), rider.getX(), rider.getY(), rider.getZ(), why);
        return true;
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        synchronized (ParaCarrierTicker.class) {
            CARRIERS.clear();
        }
    }

    static void log(String fmt, Object... args) {
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[PARA] " + String.format(java.util.Locale.ROOT, fmt, args));
    }
}
