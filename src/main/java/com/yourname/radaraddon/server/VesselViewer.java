package com.yourname.radaraddon.server;

import com.yourname.radaraddon.network.*;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.network.PacketDistributor;

final class VesselViewer {
    final ServerLevel world;
    final int radius;
    final boolean legacy;
    final Map<Long,List<VesselPart>> known=new HashMap<>();
    VesselViewer(ServerPlayer player,int radius,boolean legacy) {
        world=player.serverLevel();
        this.radius=radius;
        this.legacy=legacy;
    }
    void send(ServerPlayer p,Object packet) {
        VesselChannel.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    void retire(ServerPlayer p,long id) {
        if (known.remove(id)!=null && !legacy) send(p,VesselSnapshot.remove(id,0));
    }
    void reconcile(ServerPlayer p,ShipLodOccupancySnap s) {
        long id=s.ship.getId();
        if (legacy) {
            RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(()->p),s.legacy());
            return;
        }
        var old=known.getOrDefault(id,List.of());
        if (old.equals(s.parts)) return;
        for (var part:old)
            if (part.entity!=null && s.parts.stream().noneMatch(n->n.data.part()==part.data.part()))
                send(p,VesselSnapshot.remove(id,part.data.part()));
        for (var part:s.parts) if (!old.contains(part)) {
            if (part.pose==null) part.sample(s.ship);
            send(p,part.data);
            if (part.pose!=null) send(p,new VesselPosePacket(id,part.data.part(),part.pose));
        }
        known.put(id,List.copyOf(s.parts));
    }
}
