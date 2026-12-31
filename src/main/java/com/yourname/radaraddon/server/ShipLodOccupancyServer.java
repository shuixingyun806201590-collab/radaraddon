package com.yourname.radaraddon.server;

import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vessel.VesselKind;
import com.yourname.radaraddon.vessel.VesselRange;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.api.ships.Ship;

/** Capture only loaded yards. A saved hull can carry an existing snapshot and pose across unload. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class ShipLodOccupancyServer {
    private static final Map<ServerPlayer,VesselViewer> viewers=new IdentityHashMap<>();
    private static final Map<Long,ShipLodOccupancySnap> cache=new HashMap<>();
    private static final int LIMIT=64; // VesselLease's wire limit
    // Each tier spans the full squared distance range. Closer hulls win within a tier.
    private static final int BAND=VesselRange.BAND, HOLD=BAND*5;
    private static final Comparator<ShipLodOccupancySnap> ORDER=Comparator
            .comparingDouble((ShipLodOccupancySnap s)->s.priority).thenComparingLong(s->s.ship.getId());
    private static VesselCapture capture,paused;
    private static int tick,credits;
    private static boolean discover;

    static {
        VsPhysics.onShipDeleting(ship -> remove(VsPhysics.shipId(ship)));
        VsPhysics.onShipPooled(ShipLodOccupancyServer::remove);
    }
    private ShipLodOccupancyServer() {}

    /** Server-thread lookup of the last completed hull classification, including parked aircraft. */
    public static boolean cachedAircraft(ServerLevel level,long id){
        var snapshot=cache.get(id);
        if(snapshot==null || snapshot.world!=level || snapshot.parts.isEmpty())return false;
        int kind=snapshot.parts.get(0).lights&7;
        return kind==VesselKind.AIRCRAFT_FIXED.ordinal() || kind==VesselKind.AIRCRAFT_ROTOR.ordinal();
    }

    private static void remove(long id){
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server==null) return;
        server.execute(()->{
            if (server!=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer()) return;
            if (capture!=null && capture.ship.getId()==id) capture=null;
            if (paused!=null && paused.ship.getId()==id) paused=null;
            cache.remove(id);
            viewers.forEach((p,v)->v.retire(p,id));
        });
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent e) {
        cache.clear();
        viewers.clear();
        capture=paused=null;
        tick=credits=0;
        discover=false;
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { viewers.remove(e.getEntity()); }
    public static void subscribe(ServerPlayer p,int radius) {
        if (!VesselChannel.connected(p)) return;
        var next=new VesselViewer(p,radius,false);
        var old=viewers.get(p);
        if(old!=null)next.credits=Math.min(0,old.credits);
        viewers.put(p,next);
        discover=true;
    }
    public static void syncToPlayer(ServerPlayer p,boolean force) {
        if (VesselChannel.connected(p) && !VesselChannel.present(p.connection.connection))
            viewers.computeIfAbsent(p,k->new VesselViewer(k,VesselRange.MAX,true));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        tick++;
        viewers.entrySet().removeIf(it->it.getKey().serverLevel()!=it.getValue().world);
        if (tick%40==0) {
            var online=e.getServer().getPlayerList().getPlayers();
            viewers.keySet().removeIf(p->!online.contains(p));
            for (var p:online) if (!viewers.containsKey(p)) syncToPlayer(p,false);
        }
        if (viewers.isEmpty()) {
            cache.clear();
            capture=paused=null;
            return;
        }
        viewers.forEach((p,v)->v.begin(p));
        if (discover || tick%4==0) {
            scan();
            discover=false;
        } else for(var s:cache.values())s.priority=rank(s);
        var order=new ArrayList<>(cache.values());
        order.sort(ORDER);
        advance(order);
        for (var s:order) {
            if(s.priority>=HOLD)break;
            s.lights();
            for (int i=s.parts.size()-1;i>=0;i--) {
                var part=s.parts.get(i);
                if (part.entity!=null && !part.entity.isAlive()){
                    if(s.seen==tick && s.loaded)s.parts.remove(i);
                }
                else part.sample(s.ship);
            }
        }
        credits=Math.min(32768,credits+32768);
        var recipients=new ArrayList<>(viewers.entrySet());
        for(int i=0;i<recipients.size();i++){
            var entry=recipients.get(Math.floorMod(tick+i,recipients.size()));
            dispatch(entry.getKey(),entry.getValue(),order);
        }
    }

    private static void dispatch(ServerPlayer p,VesselViewer v,List<ShipLodOccupancySnap> order){
        for(long id:List.copyOf(v.known.keySet())){
            var s=cache.get(id);
            if(s==null || !v.retain(s))v.retire(p,id);
            else v.boundary(p,s,s.priority<HOLD);
        }
        if(v.radius==0)return;
        // Always leave room for the hulls before servicing moving child parts.
        for(var s:order) {
            if(s.priority>=HOLD)break;
            if(s.parts.isEmpty() || !v.inside(v.distanceSq(s)))continue;
            if(credits>0 && v.credits>0){
                int cost=v.cost(s);
                if(cost>0){
                    // A snapshot is indivisible on this channel. Charge large sends to future ticks.
                    credits-=cost;
                    v.credits-=cost;
                    v.reconcile(p,s);
                }
            }
            var old=v.known.get(s.ship.getId());
            if(old!=null && !v.legacy){
                // Keep the old anchor moving while a changed mesh is waiting for send credits.
                var root=old.get(0);
                if(root!=s.parts.get(0))root.sample(s.ship);
                v.pose(p,root);
            }
        }
        if(v.legacy)return;
        for(int i=0;i<order.size();i++) {
            var s=order.get(Math.floorMod(tick+i,order.size()));
            if(s.priority>=HOLD)continue;
            if(s.parts.size()<2 || !v.inside(v.distanceSq(s)))continue;
            var old=v.known.get(s.ship.getId());
            if(old!=null)for(int j=1;j<old.size();j++)v.pose(p,old.get(j));
        }
        if(tick%40==0)v.send(p,new VesselLease(v.known.keySet().stream().mapToLong(Long::longValue).toArray()));
    }

    private static double rank(ShipLodOccupancySnap s){
        double best=Double.POSITIVE_INFINITY;
        boolean fast=s.ship.getVelocity().lengthSquared()>VesselRange.FAST*VesselRange.FAST;
        for(var v:viewers.values()){
            double d2=v.distanceSq(s);
            if(v.inside(d2))best=Math.min(best,VesselRange.priority(d2,fast));
            if(best>HOLD && !s.parts.isEmpty() && v.retain(s))best=HOLD;
        }
        return best;
    }

    private static void admit(PriorityQueue<ShipLodOccupancySnap> next,ShipLodOccupancySnap s){
        s.priority=rank(s);
        if(!Double.isFinite(s.priority))return;
        if(next.size()==LIMIT){
            if(ORDER.compare(next.peek(),s)<=0)return;
            next.poll();
        }
        next.add(s);
    }

    private static void scan() {
        var next=new PriorityQueue<ShipLodOccupancySnap>(LIMIT,ORDER.reversed());
        Set<ServerLevel> worlds=new HashSet<>();
        for(var v:viewers.values())if(v.radius>0)worlds.add(v.world);
        for(var level:worlds){
            if(!VsPhysics.isLiveLevel(level))continue;
            for(var raw:VsPhysics.loadedShips(level)){
                if(!(raw instanceof LoadedShip ship))continue;
                var s=cache.get(ship.getId());
                if(s!=null)s.seen=tick;
                if(ship.getShipAABB()==null || TaovAiBridge.pooled(ship.getId()))continue;
                if(s==null || s.world!=level)s=new ShipLodOccupancySnap(level,ship);
                s.bind(ship,true);
                s.seen=tick;
                admit(next,s);
            }
            // Consult the saved index only for previously captured ships absent from loadedShips.
            boolean verify=false;
            for(var s:cache.values())if(s.world==level && s.seen!=tick && !s.parts.isEmpty()){
                if(s.loaded || tick%40==0)verify=true;
                else {s.seen=tick;admit(next,s);}
            }
            if(!verify)continue;
            for(var raw:VsPhysics.allShips(level)){
                if(!(raw instanceof Ship ship))continue;
                var s=cache.get(ship.getId());
                if(s==null || s.world!=level || s.seen==tick || s.parts.isEmpty()
                        || !VsPhysics.isShipInDimension(level,ship) || TaovAiBridge.pooled(ship.getId()))continue;
                s.seen=tick;
                s.bind(ship,false);
                admit(next,s);
            }
        }
        cache.clear();
        for(var s:next)cache.put(s.ship.getId(),s);
    }

    private static ShipLodOccupancySnap owner(VesselCapture job){
        if(job==null)return null;
        var s=cache.get(job.ship.getId());
        return s!=null && s.loaded && s.ship==job.ship && s.priority<HOLD?s:null;
    }

    private static void advance(List<ShipLodOccupancySnap> order) {
        long deadline=System.nanoTime()+2_000_000L;
        for(int slice=0;slice<2 && System.nanoTime()<deadline;slice++){
            var active=owner(capture);
            var waiting=owner(paused);
            if(active==null)capture=null;
            if(waiting==null)paused=null;
            ShipLodOccupancySnap candidate=null;
            for(var s:order){
                if(s.priority>=HOLD)break;
                if(!s.loaded || s==active || s==waiting || tick<s.retry
                        || s.sampled!=0 && tick-s.sampled<160)continue;
                if(candidate==null || s.parts.isEmpty() && !candidate.parts.isEmpty())candidate=s;
                if(s.parts.isEmpty())break;
            }
            // An expensive background read may yield its slot to a first near or moving hull.
            boolean urgent=candidate!=null && candidate.parts.isEmpty() && candidate.priority<3*BAND;
            if(active!=null && urgent && ((int)active.priority/BAND>(int)candidate.priority/BAND || !active.parts.isEmpty())){
                // A closer urgent job may replace an already paused background read.
                if(waiting==null || waiting.priority>active.priority)paused=capture;
                capture=null;
            }
            if(capture==null && paused!=null){
                var ready=owner(paused);
                if(!urgent || ready.parts.isEmpty() && ready.priority<candidate.priority){
                    capture=paused;
                    paused=null;
                }
            }
            var s=capture==null?candidate:owner(capture);
            if(s==null)return;
            try {
                if(capture==null){
                    if(!(s.ship instanceof LoadedShip ship) || ship.getShipAABB()==null
                            || !(VsPhysics.shipLevel(s.world,ship) instanceof ServerLevel yard) || !VsPhysics.isLiveLevel(yard)){
                        s.retry=tick+8;
                        continue;
                    }
                    capture=new VesselCapture(yard,ship);
                }
                int status=capture.advance(deadline);
                if(status==0)continue;
                if(status>0){s.commit(capture);s.sampled=tick;}
                else s.retry=tick+(status==-2?160:s.parts.isEmpty()?8:40);
            } catch(ConcurrentModificationException changed) {
                // A changing block table must never replace a complete snapshot with a partial one.
                s.retry=tick+4;
            } catch(RuntimeException failure) {
                s.retry=tick+40;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Vessel capture failed for {}",s.ship.getId(),failure);
            }
            capture=null;
        }
    }
}
