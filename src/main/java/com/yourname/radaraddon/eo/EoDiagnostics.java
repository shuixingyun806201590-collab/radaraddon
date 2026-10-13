package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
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
    @SubscribeEvent public static void commands(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("radaraddon_eo").requires(s->s.hasPermission(2))
                .executes(c->{
                    ServerLevel level=c.getSource().getLevel();EoMetrics m=METRICS.get(level);
                    c.getSource().sendSuccess(()->Component.literal(m==null?"光电：尚无样本":String.format(java.util.Locale.ROOT,
                            "光电设备 p95=%.3fms；在途寻的 p95=%.3fms；合计 p95=%.3fms p99=%.3fms；%s。整服MSPT需同时测量。",
                            m.percentile(.95),SEEKERS.get(level).percentile(.95),TOTAL.get(level).percentile(.95),TOTAL.get(level).percentile(.99),EoStations.diagnostics(level))),false);return 1;
                }).then(Commands.literal("reset").executes(c->{reset(c.getSource().getLevel());return 1;})));
    }
}
