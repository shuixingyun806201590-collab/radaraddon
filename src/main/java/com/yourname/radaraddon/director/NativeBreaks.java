package com.yourname.radaraddon.director;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-to-client observations within an integrated server only. No references to entities or levels in the queue. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NativeBreaks {
    private static final int LIMIT = 2048;
    private static final ArrayDeque<NativeBreak> EVENTS = new ArrayDeque<>();
    private static final Map<UUID,Long> TRACKED = new HashMap<>();
    private static final ArrayDeque<NativeRig> RIGS = new ArrayDeque<>();
    private static volatile MinecraftServer recording;
    private static int dropped, coalesced;

    private NativeBreaks() {}

    public static synchronized void start(MinecraftServer server) {
        stop();
        recording = server != null && !server.isDedicatedServer() ? server : null;
    }

    public static synchronized void stop() {
        recording = null;
        EVENTS.clear();
        TRACKED.clear();
        RIGS.clear();
        dropped = 0;
        coalesced = 0;
    }

    @SubscribeEvent
    public static synchronized void stopped(ServerStoppedEvent event) {
        if (event.getServer() == recording) stop();
    }

    public static synchronized NativeBreak poll(long through) {
        return EVENTS.isEmpty() || EVENTS.peekFirst().tick()>through ? null : EVENTS.pollFirst();
    }
    public static synchronized void follow(UUID part,long ship) {
        if (recording!=null && TRACKED.size()<96) TRACKED.put(part,ship);
    }
    public static synchronized NativeRig nextRig() {
        // Client ticks can arrive in bursts. Keep contiguous server samples and bound lag after lengthy stalls.
        if(RIGS.size()>10) { RIGS.removeFirst(); coalesced++; }
        return RIGS.pollFirst();
    }
    public static synchronized int coalesced() { return coalesced; }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e) {
        if(recording==null || e.phase!=TickEvent.Phase.END || e.getServer()!=recording) return;
        var level=e.getServer().overworld();
        synchronized(NativeBreaks.class) {
            if(!accepting(level) || TRACKED.isEmpty()) return;
            var hulls=new HashMap<Long,NativeHull>();
            var joints=new HashMap<UUID,NativePose>();
            for(var entry:TRACKED.entrySet()) {
                if(!(level.getEntity(entry.getKey()) instanceof CranePartEntity part) || !part.isAlive()) continue;
                if(hulls.computeIfAbsent(entry.getValue(),id->VsPhysics.recordedRig(level,id))==null) continue;
                double[] q=part.rotation();
                joints.put(entry.getKey(),new NativePose(part.position().add(.5,.5,.5),q[1],q[2],q[3],q[0]));
            }
            if(RIGS.size()>=32) {RIGS.removeFirst();dropped++;}
            RIGS.addLast(new NativeRig(level.getGameTime(),Map.copyOf(hulls),Map.copyOf(joints)));
        }
    }
    public static synchronized int dropped() { return dropped; }

    /** Do not resolve hulls, build descriptions or acquire a lock on an unrecorded hit. */
    public static boolean accepting(ServerLevel level) {
        MinecraftServer server = recording;
        return server != null && level != null && level.getServer() == server && server.isSameThread()
                && level.dimension() == Level.OVERWORLD && server.overworld() == level;
    }

    public static synchronized void note(ServerLevel level, String kind, long ship, double x, double y, double z,
                                         String detail, UUID entity) {
        if (!accepting(level)) return;
        if (EVENTS.size() >= LIMIT || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            if (dropped < Integer.MAX_VALUE) dropped++;
            return;
        }
        EVENTS.addLast(new NativeBreak(kind, ship, level.getGameTime(), x, y, z, detail,
                entity == null ? "" : entity.toString()));
    }
}
