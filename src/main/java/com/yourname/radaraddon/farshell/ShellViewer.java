package com.yourname.radaraddon.farshell;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Per-connection known set. Removal releases both the instance and its last model reference. */
final class ShellViewer {
    private final Map<Integer,ShellKnown> known=new HashMap<>();
    private final Map<Long,Integer> refs=new HashMap<>();
    private long nextTime;
    private final ServerPlayer player;
    private final com.yourname.radaraddon.campaign.CampaignGroundView ground =
            new com.yourname.radaraddon.campaign.CampaignGroundView();
    private int bytes;
    ShellViewer(ServerPlayer player){this.player=player;}

    private void ref(long hash){refs.merge(hash,1,Integer::sum);}
    private void unref(long hash){refs.computeIfPresent(hash,(key,n)->n==1?null:n-1);}
    void send(ShellWorld world,long now,Vec3 eye){
        if(nextTime>now)return;
        nextTime=now+1;
        if(Math.floorMod(now+player.getId(),GroundImage.PERIOD)==0){
            GroundImage image=ground.snapshot(world.level,player,eye);
            if(image!=null)ShellNetwork.send(player,image);
        }
        var dim=world.level.dimension().location();
        ArrayList<FarProxyPosePacket> batch=null;
        int cold=0;
        boolean vessel=com.yourname.radaraddon.network.VesselChannel.present(player.connection.connection);
        for(var s:world.bodies.values()){
            if(vessel && s.target==null && ("vs".equals(s.kind)||s.shipMounted))continue;
            if(!s.ready()||s.center.distanceToSqr(eye)>(s.target==null?2500*2500:2000*2000))continue;
            var k=known.get(s.token);
            if(k!=null)k.seen=now;
            boolean enter=k==null||k.hash!=s.hash||k.entity!=s.entity||k.visual!=s.visual;
            if(enter){
                if(!refs.containsKey(s.hash)){
                    if(cold>=4 || bytes>=65536)continue;
                    var data=new ShellPacket(s.mesh==null?ShellPacket.CELLS:ShellPacket.MESH,dim);
                    data.hash=s.hash;data.shape=s.shape;data.mesh=s.mesh;
                    ShellNetwork.send(player,data);cold++;
                    bytes+=s.mesh==null?s.shape.xyz.length*6:s.mesh.count()*10;
                }
                if(k!=null)unref(k.hash);
                ref(s.hash);
                var meta=new ShellPacket(ShellPacket.SPAWN,dim);
                meta.token=s.token;meta.id=s.id;meta.hash=s.hash;meta.entity=s.entity;
                meta.faction=s.faction;meta.kind=s.kind;meta.lost=(BitSet)s.lost.clone();meta.visual=s.visual;
                ShellNetwork.send(player,meta);
                k=new ShellKnown();k.damage=meta.lost;k.hash=s.hash;k.seen=now;k.entity=s.entity;k.version=s.revision;
                k.visual=s.visual;
                known.put(s.token,k);
            }
            if(!enter && k.version!=s.revision){
                BitSet delta=(BitSet)s.lost.clone();delta.andNot(k.damage);
                if(!delta.isEmpty()){
                    ShellPacket damage=new ShellPacket(ShellPacket.DAMAGE,dim);
                    damage.token=s.token;damage.lost=delta;ShellNetwork.send(player,damage);
                    k.damage=(BitSet)s.lost.clone();
                }
                k.version=s.revision;enter=true;
            }
            if(enter||now-k.sent>=s.period()){
                if(batch==null)batch=new ArrayList<>();
                batch.add(new FarProxyPosePacket(s.token,s.center,new org.joml.Quaternionf(s.rotation),s.velocity,s.flags));
                k.sent=now;
            }
        }
        bytes=0;
        for(var it=known.entrySet().iterator();it.hasNext();){
            var entry=it.next();var k=entry.getValue();if(k.seen==now)continue;
            ShellPacket remove=new ShellPacket(ShellPacket.REMOVE,dim);remove.token=entry.getKey();
            ShellNetwork.send(player,remove);unref(k.hash);it.remove();
        }
        if(batch!=null){var p=new ShellPacket(ShellPacket.POSE,dim);p.poses=batch;ShellNetwork.send(player,p);}
    }
}
