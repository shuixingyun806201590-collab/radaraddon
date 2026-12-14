package com.yourname.radaraddon.vs2;

import java.util.*;
import org.valkyrienskies.physics_api.PhysicsBodyReference;
import org.valkyrienskies.physics_api.VoxelShapeReference;

/** Worker writes go to a separate bucket from the previous published interval. */
public final class ShipCostMeter {
    private static volatile boolean enabled;
    private static volatile int queueDepth;
    private static volatile long queueTime;
    public static void queue(Queue<?> input) {
        int n=0;
        for (Object ignored:input) if (++n>=64) break;
        queueDepth=n; queueTime=System.nanoTime();
    }
    static int queueDepth() { return System.nanoTime()-queueTime<1_500_000_000L ? queueDepth : -1; }
    private static Map<Long,ShipCostMeter> current = new HashMap<>();
    private static Map<Long,ShipCostMeter> last = Map.of();
    private static final Map<Long,List<Long>> previous = new HashMap<>();
    private static final Map<Long,Long> previousNs = new HashMap<>();
    final Map<String,Long> controllers = new HashMap<>();
    long javaNs, islandNs, peak, forces, torques, calls, largestChange;
    int samples, alone, changes, world, bodies, chunks=-1, steps, original;
    List<Long> members = List.of();
    String change = "";
    private ShipCostMeter() {}
    public static boolean enabled() { return enabled; }
    private static ShipCostMeter get(long id) { return current.computeIfAbsent(id, k -> new ShipCostMeter()); }
    static synchronized void configure(boolean on) {
        enabled = on;
        if (!on) {
            current.clear(); last=Map.of(); previous.clear(); previousNs.clear();
        }
    }
    public static synchronized void inducer(long id, Class<?> type, long ns) {
        if (!enabled || id <= 0) return;
        ShipCostMeter m=get(id);
        m.calls++;
        m.javaNs+=ns;
        m.controllers.merge(type.getName(),ns,Long::sum);
    }
    static synchronized void body(long id, PhysicsBodyReference<?> body, int force, int torque) {
        if (!enabled || id <= 0) return;
        ShipCostMeter m=get(id);
        m.forces+=force;
        m.torques+=torque;
        if (m.chunks == -1) {
            m.chunks=-2;
            try {
                if (body.getCollisionShape() instanceof VoxelShapeReference v) m.chunks=v.getVoxelChunkCount();
            } catch (Exception unavailable) { m.chunks=-2; }
        }
    }
    static synchronized void scheduled(long id, int base, int n) {
        if (!enabled) return;
        ShipCostMeter m=get(id);
        m.steps=n;
        m.original=base;
    }
    static synchronized void island(int world, int count, List<Long> ships, long ns) {
        if (!enabled || ships.isEmpty()) return;
        List<Long> sorted=ships.size()==1 ? ships : ships.stream().sorted().toList();
        for (long id:sorted) {
            ShipCostMeter m=get(id);
            m.samples++;
            m.islandNs+=ns;
            if (count==1) m.alone++;
            if (ns>m.peak) {
                m.peak=ns; m.members=sorted; m.world=world; m.bodies=count;
            }
            if (count>64 || count != sorted.size()) { previous.remove(id); previousNs.remove(id); continue; }
            var old=previous.put(id,sorted);
            Long before=previousNs.put(id,ns);
            if (old==null || before==null || sorted.equals(old)) continue;
            m.changes++;
            if (Math.abs(ns-before) >= Math.abs(m.largestChange)) {
                m.largestChange=ns-before;
                m.change=delta(sorted,old,"+")+delta(old,sorted,"-");
            }
        }
    }
    private static String delta(List<Long> a, List<Long> b, String sign) {
        if (a.size()>64 || b.size()>64) return sign+"组("+a.size()+")";
        StringBuilder out=new StringBuilder();
        for(long id:a) if(!b.contains(id)) {
            out.append(sign).append(id).append(' ');
            if (out.length()>40) break;
        }
        return out.toString();
    }
    static synchronized void publish() {
        last=current;
        current=new HashMap<>();
        previous.keySet().removeIf(id -> !last.containsKey(id) || last.get(id).samples==0);
        previousNs.keySet().retainAll(previous.keySet());
    }
    static Map<Long,ShipCostMeter> last() { return last; }
}
