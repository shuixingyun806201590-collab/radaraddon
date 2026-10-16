package com.yourname.radaraddon.munition.runtime;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Tick event envelope, not wall-clock TPS. The server thread owns all fields. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionServerTiming {
    private static MunitionTiming times=new MunitionTiming();
    private static long start, ticks, over50;
    private MunitionServerTiming() {}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void begin(TickEvent.ServerTickEvent event) {
        if(event.phase==TickEvent.Phase.START)start=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void end(TickEvent.ServerTickEvent event) {
        if(event.phase==TickEvent.Phase.END && start!=0) {
            long duration=System.nanoTime()-start; start=0;
            times.add(duration); ticks++; if(duration>50_000_000)over50++;
        }
    }
    public static double percentile(double fraction) { return times.percentile(fraction); }
    public static long over50() { return over50; }
    public static long ticks() { return ticks; }
    public static String report() {
        return String.format(java.util.Locale.ROOT,"整服tick事件区间p95=%.3fms p99=%.3fms，>50ms=%d/%d",times.percentile(.95),times.percentile(.99),over50,ticks);
    }
    public static void reset() { times=new MunitionTiming(); ticks=over50=start=0; }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { reset(); }
}
