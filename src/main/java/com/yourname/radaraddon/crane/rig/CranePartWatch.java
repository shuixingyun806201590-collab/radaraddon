package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A shipyard section without blocks may hold a live entity without ticking it.
 * Check just the joined parts, after every owner's opportunity to pose or reclaim them. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CranePartWatch {
    private static final Map<ServerLevel,Set<CranePartEntity>> PARTS=new WeakHashMap<>();

    private CranePartWatch() {}

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof CranePartEntity e
                && VsPhysics.isLiveLevel(level))
            PARTS.computeIfAbsent(level,k->Collections.newSetFromMap(new WeakHashMap<>())).add(e);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) PARTS.remove(level);
    }

    @SubscribeEvent
    public static void endTick(TickEvent.LevelTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        var parts=PARTS.get(level);
        if (parts==null) return;
        for (var it=parts.iterator();it.hasNext();) {
            var part=it.next();
            if (!part.isAlive() || part.level()!=level) it.remove();
            else if (part.isAddedToWorld()) part.checkOwner(level);
        }
    }
}
