package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.munitions.ClusterSubOps;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * CLU-1: the bombsight's height of burst goes onto the cluster canister it drops. NordenSightBlockEntity opens a window around
 * its own rack fire (server thread, inside one call); a cluster canister joining the level in it gets ClusterSubOps.NBT_HOB
 * before its first tick. KG cluster canisters are ClusterbombtansheEntity too. Nothing else is stamped, so every other drop path
 * keeps the timer. Top-level class (EventBus subscriber).
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NordenHobStamp {
    private static int pending;
    private static Thread owner;

    private NordenHobStamp() {}

    static void begin(int hob) { pending = hob; owner = Thread.currentThread(); }

    static void end() { pending = 0; owner = null; }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent e) {
        if (pending <= 0 || owner != Thread.currentThread() || e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof ClusterbombtansheEntity can && !can.getPersistentData().contains(ClusterSubOps.NBT_HOB)) {
            can.getPersistentData().putInt(ClusterSubOps.NBT_HOB, pending);
        }
    }
}
