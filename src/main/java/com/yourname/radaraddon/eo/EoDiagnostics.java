package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Measures the sum of EO station work in a level tick, including idle zero samples. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoDiagnostics {
    private static final Map<ServerLevel,EoMetrics> METRICS=new WeakHashMap<>();
    private static final Map<ServerLevel,Long> CURRENT=new WeakHashMap<>();
    private static final Map<ServerLevel,EoMetrics> SEEKERS=new WeakHashMap<>(), TOTAL=new WeakHashMap<>();
    private static final Map<ServerLevel,Long> CURRENT_SEEKERS=new WeakHashMap<>();
    private EoDiagnostics(){}
    public static void add(ServerLevel level,long nanos){CURRENT.merge(level,nanos,Long::sum);}
    public static void addSeeker(ServerLevel level,long nanos){CURRENT_SEEKERS.merge(level,nanos,Long::sum);}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase==TickEvent.Phase.END&&e.level instanceof ServerLevel level){
            long stations=CURRENT.getOrDefault(level,0L), seekers=CURRENT_SEEKERS.getOrDefault(level,0L);
            METRICS.computeIfAbsent(level,l->new EoMetrics()).sample(stations);
            SEEKERS.computeIfAbsent(level,l->new EoMetrics()).sample(seekers);
            TOTAL.computeIfAbsent(level,l->new EoMetrics()).sample(stations+seekers);
            CURRENT.remove(level);CURRENT_SEEKERS.remove(level);
        }
    }
    private static void reset(ServerLevel level){METRICS.remove(level);CURRENT.remove(level);SEEKERS.remove(level);TOTAL.remove(level);CURRENT_SEEKERS.remove(level);}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel l)reset(l);}
}
