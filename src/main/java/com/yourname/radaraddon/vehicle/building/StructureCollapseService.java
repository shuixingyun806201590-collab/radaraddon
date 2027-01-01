package com.yourname.radaraddon.vehicle.building;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Shared by all dimensions, accessed from the server thread only. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class StructureCollapseService {
    private static final StructureSchedule JOBS=new StructureSchedule();
    private static final Map<ServerLevel,StructureLevel> SITES=new IdentityHashMap<>();
    private static final Set<FallingStructureEntity> ACTIVE=Collections.newSetFromMap(new IdentityHashMap<>());

    private StructureCollapseService() {}

    public static void breach(ServerLevel level, BlockPos pos, long now) {
        JOBS.breach(SITES.computeIfAbsent(level,StructureLevel::new),pos.asLong(),now);
    }

    static void added(FallingStructureEntity entity) { ACTIVE.add(entity); }
    static void removed(FallingStructureEntity entity) { ACTIVE.remove(entity); }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase==TickEvent.Phase.END && JOBS.size()>0)
            JOBS.tick(event.getServer().getTickCount(), ACTIVE.size());
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            StructureLevel site=SITES.remove(level);
            if (site!=null) JOBS.unload(site);
            ACTIVE.removeIf(e->e.level()==level);
        }
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        ACTIVE.clear();
        SITES.clear();
        JOBS.clear();
    }
}
