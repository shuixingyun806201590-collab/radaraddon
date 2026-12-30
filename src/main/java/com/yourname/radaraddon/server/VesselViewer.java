package com.yourname.radaraddon.server;

import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vessel.VesselPose;
import com.yourname.radaraddon.vessel.VesselRange;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

final class VesselViewer {
    final ServerLevel world;
    final int radius;
    final boolean legacy;
    final Map<Long,List<VesselPart>> known=new HashMap<>();
    private final Map<VesselPart,VesselPose> sent=new IdentityHashMap<>();
    private final Set<Long> held=new HashSet<>();
    private final int rangeSq,releaseSq;
    private Vec3 eye;
    int credits;
    private int deltas;
    VesselViewer(ServerPlayer player,int radius,boolean legacy) {
        world=player.serverLevel();
        this.radius=Math.max(0,Math.min(radius,VesselRange.MAX));
        rangeSq=this.radius*this.radius;
        int release=this.radius+VesselRange.RELEASE-VesselRange.MAX;
        releaseSq=release*release;
        this.legacy=legacy;
    }
    void begin(ServerPlayer player) {
        eye=radius>0?VsPhysics.viewerPosition(player):null;
        credits=Math.min(8192,credits+8192);
        deltas=128;
    }
    double distanceSq(ShipLodOccupancySnap s) {
        if(eye==null || s.world!=world)return Double.POSITIVE_INFINITY;
        var at=s.ship.getTransform().getPositionInWorld();
        return eye.distanceToSqr(at.x(),at.y(),at.z());
    }
    boolean retain(ShipLodOccupancySnap s){return distanceSq(s)<releaseSq;}
    boolean inside(double distanceSq){return radius>0 && distanceSq<=rangeSq;}
    void send(ServerPlayer p,Object packet) {
        VesselChannel.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    void retire(ServerPlayer p,long id) {
        held.remove(id);
        var old=known.remove(id);
        if(old==null)return;
        old.forEach(sent::remove);
        if(!legacy)send(p,VesselSnapshot.remove(id,0));
    }
    void boundary(ServerPlayer p,ShipLodOccupancySnap s,boolean sampled){
        if(legacy)return;
        long id=s.ship.getId();
        if(inside(distanceSq(s))){held.remove(id);return;}
        if(!held.add(id))return;
        // Tell the distant proxy to cross the boundary once, then leave the lease silent.
        var old=known.get(id);
        var root=old.get(0);
        if(!sampled || root!=s.parts.get(0))root.sample(s.ship);
        if(root.pose!=null){
            send(p,new VesselPosePacket(id,0,root.pose,root.lights));
            deltas--;
        }
        old.forEach(sent::remove);
    }
    int cost(ShipLodOccupancySnap s){
        var old=known.getOrDefault(s.ship.getId(),List.of());
        if(old.equals(s.parts))return 0;
        int cells=0;
        for(var part:s.parts)if(!old.contains(part))cells+=part.data.cells().positions().length;
        return Math.max(4096,cells);
    }
    void reconcile(ServerPlayer p,ShipLodOccupancySnap s) {
        long id=s.ship.getId();
        if (legacy) {
            RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(()->p),s.legacy());
            known.put(id,List.copyOf(s.parts));
            return;
        }
        var old=known.getOrDefault(id,List.of());
        if (old.equals(s.parts)) return;
        for (var part:old) {
            if (!s.parts.contains(part))sent.remove(part);
            if (part.data.part()!=0 && s.parts.stream().noneMatch(n->n.data.part()==part.data.part()))
                send(p,VesselSnapshot.remove(id,part.data.part()));
        }
        for (var part:s.parts) if (!old.contains(part)) {
            if (part.pose==null) part.sample(s.ship);
            send(p,part.data);
            pose(p,part);
        }
        known.put(id,List.copyOf(s.parts));
    }
    // Per-viewer history catches up after a range hold even if the vessel has since stopped.
    void pose(ServerPlayer p,VesselPart part){
        if(legacy || deltas==0 || part.pose==null || sent.get(part)==part.pose)return;
        send(p,new VesselPosePacket(part.data.ship(),part.data.part(),part.pose,part.lights));
        sent.put(part,part.pose);
        deltas--;
    }
}
