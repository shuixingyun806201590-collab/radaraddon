package com.yourname.radaraddon.crew;

import java.util.UUID;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

record CrewLink(UUID a, UUID b) {
    private static final Map<CrewLink,UUID> ACTIVE = new HashMap<>(), MEMORY = new HashMap<>();
    private static final Set<CrewLink> BOTH = new HashSet<>();
    private static final Map<CrewLink,long[]> EDGES = new HashMap<>();
    private static CrewLink key(CrewVehicle one, CrewVehicle two) {
        return one.id.compareTo(two.id)<0 ? new CrewLink(one.id,two.id) : new CrewLink(two.id,one.id);
    }
    boolean contains(UUID id) { return a.equals(id)||b.equals(id); }
    static boolean physical(ServerLevel l, long a, long b) {
        Object x=VsPhysics.loadedShipById(l,a), y=VsPhysics.loadedShipById(l,b);
        if (a==b || x==null || y==null) return false;
        long now=System.nanoTime();
        for (var t:TetherRegistry.links(a).values()) if (t.otherShip==b && TetherRegistry.fresh(t,now)) return true;
        for (var t:TetherRegistry.links(b).values()) if (t.otherShip==a && TetherRegistry.fresh(t,now)) return true;
        return children(l,x).contains(b) || children(l,y).contains(a);
    }
    static Set<Long> children(ServerLevel l, Object ship) {
        return BlueprintControlCraft.discoverCompanionShipIds(l,VsPhysics.localBounds(ship),VsPhysics.shipId(ship),ship);
    }
    static boolean joined(CrewVehicle v, CrewVehicle other) {
        return BOTH.contains(key(v,other)) || v.paired.contains(other.id) && other.paired.contains(v.id);
    }
    static boolean pending(CrewVehicle v, CrewVehicle other) { return other.id.equals(ACTIVE.get(key(v,other))); }
    static boolean vote(ServerLevel l, long x, long y, UUID actor, boolean remember, boolean cancel) {
        CrewVehicleData data=CrewVehicleData.get(l.getServer());
        CrewVehicle v=data.live.get(x), other=data.live.get(y);
        if (v==null || other==null || v==other || !v.manages(actor) || remember && !actor.equals(v.owner)) return false;
        CrewLink k=key(v,other);
        if (cancel) {
            v.paired.remove(other.id); other.paired.remove(v.id); data.setDirty(); reset(k); return true;
        }
        if (!physical(l,x,y)) return false;
        EDGES.put(k,new long[]{x,y});
        if (other.id.equals(ACTIVE.get(k)) || other.manages(actor) && v.owner.equals(other.owner) && actor.equals(v.owner)) BOTH.add(k);
        else ACTIVE.put(k,v.id);
        if (remember) {
            if (other.id.equals(MEMORY.get(k)) || actor.equals(other.owner)) {
                v.paired.add(other.id); other.paired.add(v.id); data.setDirty();
                reset(k);
            } else MEMORY.put(k,v.id);
        }
        return true;
    }
    static void reset(CrewLink k) {
        ACTIVE.remove(k); MEMORY.remove(k); BOTH.remove(k); EDGES.remove(k);
    }
    static void detach(UUID id) { for (CrewLink k:new ArrayList<>(EDGES.keySet())) if (k.contains(id)) reset(k); }
    static void clear() { ACTIVE.clear(); MEMORY.clear(); BOTH.clear(); EDGES.clear(); }
    static void tick(net.minecraft.server.MinecraftServer server) {
        for (CrewLink k:new ArrayList<>(EDGES.keySet())) {
            long[] ends=EDGES.get(k);
            boolean connected=false;
            for (ServerLevel l:server.getAllLevels()) if (physical(l,ends[0],ends[1])) { connected=true; break; }
            if (!connected) reset(k);
        }
    }

    /** Discovery requires a live connector. Merely touching a hull grants no access. */
    static Map<Long,Object> scope(ServerLevel l, long id, CrewVehicle v, Set<Long> candidates) {
        Map<Long,Object> out=new LinkedHashMap<>();
        Object ship=VsPhysics.loadedShipById(l,id);
        if (ship==null) return out;
        out.put(id,ship);
        var data=CrewVehicleData.get(l.getServer());
        Deque<Object> todo=new ArrayDeque<>(); todo.add(ship);
        while (!todo.isEmpty()) {
            Object parent=todo.remove();
            for (long cid:children(l,parent)) {
                if (cid<=0 || out.containsKey(cid)) continue;
                CrewVehicle other=data.live.get(cid);
                if (other!=null) { if (parent==ship) candidates.add(cid); continue; }
                var claim=com.yourname.radaraddon.shipyard.ShipYardSavedData.get(l).worldClaims.get(cid);
                if (claim!=null && (v==null || !claim.equals(v.owner))) continue;
                Object child=VsPhysics.loadedShipById(l,cid);
                if (child!=null) { out.put(cid,child); todo.add(child); }
            }
        }
        if (v!=null) {
            for (var e:data.live.entrySet()) {
                long peer=e.getKey();
                if (peer==id) continue;
                boolean rope=TetherRegistry.links(peer).values().stream().anyMatch(t->t.otherShip==id)
                    || TetherRegistry.links(id).values().stream().anyMatch(t->t.otherShip==peer);
                if ((rope || candidates.contains(peer) || joined(v,e.getValue()) || pending(v,e.getValue()))
                        && physical(l,id,peer)) candidates.add(peer);
            }
            for (long peer:candidates) {
                CrewVehicle other=data.live.get(peer);
                Object trailer=VsPhysics.loadedShipById(l,peer);
                if (other!=null && trailer!=null && joined(v,other)) out.put(peer,trailer);
            }
        }
        return out;
    }
}
