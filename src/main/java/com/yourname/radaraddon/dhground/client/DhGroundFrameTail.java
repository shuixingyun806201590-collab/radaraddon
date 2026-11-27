package com.yourname.radaraddon.dhground.client;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Sky-to-sky trace only. No GL calls, waits, per-frame logging or object allocation.
 * Event offsets are observations, not exact vanilla method boundaries.
 */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundFrameTail {
    static final int WIDTH=13;
    private static final long[] stamps=new long[5];
    private static final ThreadMXBean MX=ManagementFactory.getThreadMXBean();
    private static boolean active;
    private static Thread owner;
    private static long sky,flipStart,pollStart,flip,poll,flipN,pollN,cpu0,levelN,clientStart,clientTime,clientN;
    private DhGroundFrameTail() {}
    static void start() { owner=Thread.currentThread(); active=true; boundary(0); }
    static void stop() { active=false; owner=null; }
    private static boolean valid() { return active && sky!=0 && Thread.currentThread()==owner; }
    private static long cpu() {
        return MX.isCurrentThreadCpuTimeSupported() && MX.isThreadCpuTimeEnabled()?MX.getCurrentThreadCpuTime():-1;
    }
    static void boundary(long t) {
        sky=t; Arrays.fill(stamps,-1); flipStart=pollStart=0;
        flip=poll=flipN=pollN=levelN=0; clientStart=clientTime=clientN=0; cpu0=cpu();
    }
    private static void mark(int i) {
        if(valid() && stamps[i]<0) stamps[i]=System.nanoTime()-sky;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void levelEnd(RenderLevelStageEvent e) {
        if(valid() && e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL) { levelN++; mark(0); }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void tickHigh(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.END) mark(1); else mark(3);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tickLow(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.END) mark(2); else mark(4);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void clientTickStart(TickEvent.ClientTickEvent e) {
        if(valid() && e.phase==TickEvent.Phase.START) clientStart=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void clientTickEnd(TickEvent.ClientTickEvent e) {
        if(valid() && e.phase==TickEvent.Phase.END && clientStart!=0) {
            clientTime+=System.nanoTime()-clientStart; clientN++; clientStart=0;
        }
    }
    public static void flipBegin() { if(valid()) flipStart=System.nanoTime(); }
    public static void flipEnd() {
        if(valid() && flipStart!=0) { flip+=System.nanoTime()-flipStart; flipN++; flipStart=0; }
    }
    public static void pollBegin() { if(valid()) pollStart=System.nanoTime(); }
    public static void pollEnd() {
        if(valid() && pollStart!=0) { poll+=System.nanoTime()-pollStart; pollN++; pollStart=0; }
    }
    static void copy(long[] rows,int at,long end) {
        long span=end-sky;
        for(int i=0;i<5;i++) rows[at+i]=stamps[i]>=0 && stamps[i]<=span?stamps[i]:-1;
        rows[at+5]=flipN>0?flip:-1; rows[at+6]=pollN>0?poll:-1;
        rows[at+7]=flipN; rows[at+8]=pollN;
        long c=cpu(); rows[at+9]=c>=0 && cpu0>=0?Math.max(0,c-cpu0):-1;
        rows[at+10]=levelN;
        rows[at+11]=clientN>0?clientTime:-1; rows[at+12]=clientN;
    }
}
