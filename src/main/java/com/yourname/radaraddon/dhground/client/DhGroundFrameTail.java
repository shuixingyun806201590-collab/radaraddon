package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraftforge.event.level.ChunkEvent;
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
    static final int WIDTH=11;
    private static final long[] stamps=new long[5];
    private static final ThreadMXBean MX=ManagementFactory.getThreadMXBean();
    private static volatile boolean active;
    private static long clientStart,serverStart,postStart,allocStart;
    private static long serverEnd;
    private static int starts,ends;
    private static final DhGroundFrameEvidence evidence=new DhGroundFrameEvidence();
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if(!active)return;
        if(e.phase==TickEvent.Phase.START) {
            allocStart=DhGroundFrameClock.threadAllocated();
            clientStart=System.nanoTime();
            postStart=0;
        } else if(clientStart!=0) {
            // Keep the old endpoint so existing traces remain comparable.
            postStart=System.nanoTime();
            CombatPerfProbe.add(CombatPerfProbe.CLIENT_TICK_NS,postStart-clientStart);
            CombatPerfProbe.count(CombatPerfProbe.CLIENT_TICKS);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void clientTickTail(TickEvent.ClientTickEvent e) {
        if(!active || clientStart==0)return;
        if(e.phase==TickEvent.Phase.START) {
            CombatPerfProbe.end(CombatPerfProbe.CLIENT_PRE_NS,clientStart);
        } else if(postStart!=0) {
            long now=System.nanoTime();
            CombatPerfProbe.add(CombatPerfProbe.CLIENT_POST_NS,now-postStart);
            CombatPerfProbe.max(CombatPerfProbe.CLIENT_TICK_MAX_NS,now-clientStart);
            long allocated=DhGroundFrameClock.threadAllocated();
            if(allocStart>=0 && allocated>=allocStart)
                CombatPerfProbe.add(CombatPerfProbe.CLIENT_TICK_ALLOC_BYTES,allocated-allocStart);
            clientStart=postStart=0;
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void serverTick(TickEvent.ServerTickEvent e) {
        if(!active)return;
        if(e.phase==TickEvent.Phase.START) serverStart=System.nanoTime();
        else if(serverStart!=0) {
            long now = System.nanoTime();
            CombatPerfProbe.max(CombatPerfProbe.SERVER_TICK_MAX_NS,now-serverStart);
            if(serverEnd != 0) CombatPerfProbe.max(CombatPerfProbe.SERVER_GAP_NS,now-serverEnd);
            serverEnd=now;
            CombatPerfProbe.count(CombatPerfProbe.SERVER_TICKS);
            serverStart=0;
        }
    }
    @SubscribeEvent public static void load(ChunkEvent.Load e) {
        if(e.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) {
            DhGroundNearCoverage.chunkChanged(e.getChunk().getPos().x, e.getChunk().getPos().z);
            if(active) CombatPerfProbe.count(CombatPerfProbe.CHUNK_LOADS);
        }
    }
    @SubscribeEvent public static void unload(ChunkEvent.Unload e) {
        if(e.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) {
            DhGroundNearCoverage.chunkChanged(e.getChunk().getPos().x, e.getChunk().getPos().z);
            if(active) CombatPerfProbe.count(CombatPerfProbe.CHUNK_UNLOADS);
        }
    }
    private static Thread owner;
    private static long sky,flipStart,pollStart,flip,poll,flipN,pollN,cpu0,levelN;
    private DhGroundFrameTail() {}
    static void start() { owner=Thread.currentThread(); clientStart=postStart=serverStart=serverEnd=0; evidence.begin(); active=true; boundary(0); }
    static void stop() { active=false; clientStart=postStart=0; owner=null; }
    private static boolean valid() { return active && sky!=0 && Thread.currentThread()==owner; }
    private static long cpu() {
        return MX.isCurrentThreadCpuTimeSupported() && MX.isThreadCpuTimeEnabled()?MX.getCurrentThreadCpuTime():-1;
    }
    static void boundary(long t) {
        sky=t; Arrays.fill(stamps,-1); flipStart=pollStart=0;
        starts=ends=0; flip=poll=flipN=pollN=levelN=0; cpu0=cpu();
    }
    private static void mark(int i) {
        if(valid() && stamps[i]<0) stamps[i]=System.nanoTime()-sky;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void levelEnd(RenderLevelStageEvent e) {
        if(valid() && e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL) { levelN++; mark(0); FlightGpuTrace.mark(1); }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void tickHigh(TickEvent.RenderTickEvent e) {
        if(!valid())return;
        if(e.phase==TickEvent.Phase.END) { ends++; mark(1); }
        else { starts++; mark(3); }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tickLow(TickEvent.RenderTickEvent e) {
        if(e.phase==TickEvent.Phase.END) { mark(2); if(valid()) FlightGpuTrace.mark(2); } else mark(4);
    }
    public static void flipBegin() { if(valid()) flipStart=System.nanoTime(); }
    public static void flipEnd() {
        if(valid() && flipStart!=0) { flip+=System.nanoTime()-flipStart; flipN++; flipStart=0; }
    }
    public static void pollBegin() { if(valid()) pollStart=System.nanoTime(); }
    public static void pollEnd() {
        if(valid() && pollStart!=0) { poll+=System.nanoTime()-pollStart; pollN++; pollStart=0; }
    }
    static void presented(long[] rows,int at) { evidence.sample(rows,at); }

    static int copy(long[] rows,int at,long end) {
        long span=end-sky;
        for(int i=0;i<5;i++) rows[at+i]=stamps[i]>=0 && stamps[i]<=span?stamps[i]:-1;
        rows[at+5]=flipN>0?flip:-1; rows[at+6]=pollN>0?poll:-1;
        rows[at+7]=flipN; rows[at+8]=pollN;
        long c=cpu(); rows[at+9]=c>=0 && cpu0>=0?Math.max(0,c-cpu0):-1;
        rows[at+10]=levelN;
        return DhGroundFrameEvidence.classify(rows,at,starts,ends);
    }
}
