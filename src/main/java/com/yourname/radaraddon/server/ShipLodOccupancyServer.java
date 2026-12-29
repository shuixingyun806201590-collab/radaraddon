package com.yourname.radaraddon.server;

import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.network.*;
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

/** One capture admitted per 40-tick pulse across all players. Pose updates never visit block tables. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class ShipLodOccupancyServer {
    private static final Map<ServerPlayer,VesselViewer> viewers=new IdentityHashMap<>();
    private static final Map<Long,ShipLodOccupancySnap> cache=new LinkedHashMap<>();
    private static VesselCapture capture;
    private static int tick;
    static {
        VsPhysics.onShipDeleting(ship -> {
            var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server==null) return;
            long id=VsPhysics.shipId(ship);
            server.execute(()->{
                if (server!=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer()) return;
                if (capture!=null && capture.ship.getId()==id) capture=null;
                cache.remove(id);
                viewers.forEach((p,v)->v.retire(p,id));
            });
        });
    }
    private ShipLodOccupancyServer() {}

    @SubscribeEvent public static void stop(ServerStoppedEvent e) {
        cache.clear();
        viewers.clear();
        capture=null;
        tick=0;
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { viewers.remove(e.getEntity()); }
    public static void subscribe(ServerPlayer p,int radius) {
        int range=Math.max(0,Math.min(radius,8192));
        if (!VesselChannel.connected(p)) return;
        viewers.put(p,new VesselViewer(p,range,false));
    }
    public static void syncToPlayer(ServerPlayer p,boolean force) {
        if (VesselChannel.connected(p) && !VesselChannel.present(p.connection.connection))
            viewers.computeIfAbsent(p,k->new VesselViewer(k,8192,true));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        tick++;
        if (tick%40==0) {
            var online=e.getServer().getPlayerList().getPlayers();
            viewers.entrySet().removeIf(it->!online.contains(it.getKey()) || it.getKey().serverLevel()!=it.getValue().world);
            for (var p:online) if (!viewers.containsKey(p)) syncToPlayer(p,false);
            pulse();
        }
        if (capture!=null) advance();
        if (tick%5==0) {
            for (var entry:viewers.entrySet()) {
                var v=entry.getValue();
                if (v.known.isEmpty()) continue;
                for (long id:List.copyOf(v.known.keySet())) {
                    var s=cache.get(id);
                    if (s==null || s.ship.getShipAABB()==null || !visible(entry.getKey(),v,s)) v.retire(entry.getKey(),id);
                }
            }
        }
        for (var s:cache.values()) {
            if (s.parts.isEmpty()) continue;
            for (int i=s.parts.size()-1;i>=0;i--) {
                var part=s.parts.get(i);
                if (part.entity!=null && !part.entity.isAlive()) {
                    s.parts.remove(i);
                    notifyViewers(s);
                    continue;
                }
                if (!part.sample(s.ship)) continue;
                long id=part.data.ship();
                var packet=new VesselPosePacket(id,part.data.part(),part.pose);
                for (var entry:viewers.entrySet()) {
                    var viewer=entry.getValue();
                    if (viewer.known.containsKey(id)) viewer.send(entry.getKey(),packet);
                }
            }
        }
    }

    private static boolean visible(ServerPlayer p,VesselViewer v,ShipLodOccupancySnap s) {
        if (v.radius==0 || s.world!=p.serverLevel() || s.world!=v.world) return false;
        var at=s.ship.getTransform().getPositionInWorld();
        return VsPhysics.viewerPosition(p).distanceToSqr(at.x(),at.y(),at.z()) <= (double)v.radius*v.radius;
    }
    private static void notifyViewers(ShipLodOccupancySnap s) {
        for (var entry:viewers.entrySet()) {
            var v=entry.getValue();
            if (visible(entry.getKey(),v,s)) v.reconcile(entry.getKey(),s);
        }
    }

    private static void pulse() {
        Set<ServerLevel> worlds=new HashSet<>();
        for (var v:viewers.values()) if (v.radius>0) worlds.add(v.world);
        for (var level:worlds) {
            if (!VsPhysics.isLiveLevel(level)) continue;
            for (var raw:VsPhysics.loadedShips(level)) {
                if (!(raw instanceof LoadedShip ship) || ship.getShipAABB()==null || TaovAiBridge.pooled(ship.getId())) continue;
                var s=cache.get(ship.getId());
                if (s==null || s.ship!=ship) {
                    if (cache.size()>=64) continue;
                    s=new ShipLodOccupancySnap(level,ship);
                }
                for (var entry:viewers.entrySet()) if (visible(entry.getKey(),entry.getValue(),s)) {
                    s.seen=tick;
                    cache.put(ship.getId(),s);
                    break;
                }
            }
        }
        cache.values().removeIf(s->s.seen!=tick);
        for (var entry:viewers.entrySet()) {
            var v=entry.getValue();
            var p=entry.getKey();
            for (long id:List.copyOf(v.known.keySet())) {
                var s=cache.get(id);
                if (s==null || !visible(p,v,s)) v.retire(p,id);
            }
            int sent=0;
            for (var s:cache.values()) {
                if (s.parts.isEmpty() || !visible(p,v,s)) continue;
                if (v.known.getOrDefault(s.ship.getId(),List.of()).equals(s.parts)) continue;
                v.reconcile(p,s);
                if (++sent>=(v.legacy?20:2)) break;
            }
        }
        for (var entry:viewers.entrySet()) {
            var v=entry.getValue();
            if (!v.legacy && v.radius>0) v.send(entry.getKey(),new VesselLease(
                    v.known.keySet().stream().mapToLong(Long::longValue).toArray()));
        }
        if (capture!=null && !cache.containsKey(capture.ship.getId())) capture=null;
        if (capture!=null) return;
        ShipLodOccupancySnap oldest=null;
        for (var s:cache.values()) if ((s.sampled==0 || tick-s.sampled>=160)
                && (oldest==null || s.sampled<oldest.sampled)) oldest=s;
        if (oldest==null) return;
        oldest.sampled=tick;
        if (VsPhysics.shipLevel(oldest.world,oldest.ship) instanceof ServerLevel yard && VsPhysics.isLiveLevel(yard))
            capture=new VesselCapture(yard,oldest.ship);
    }
    private static void advance() {
        var job=capture;
        try {
            int status=job.advance();
            if (status==0) return;
            capture=null;
            var s=cache.get(job.ship.getId());
            if (status>0 && s!=null && s.ship==job.ship) {
                s.commit(job);
                notifyViewers(s);
            }
        } catch (ConcurrentModificationException changed) {
            // The Create table changed between bounded slices. Never publish a partial replacement.
            capture=null;
            var s=cache.get(job.ship.getId());
            if (s!=null) s.sampled=0;
        } catch (RuntimeException failure) {
            capture=null;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Vessel capture failed for {}",job.ship.getId(),failure);
        }
    }
}
