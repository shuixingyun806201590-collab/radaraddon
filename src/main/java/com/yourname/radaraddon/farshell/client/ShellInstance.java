package com.yourname.radaraddon.farshell.client;

import com.yourname.radaraddon.farshell.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.BitSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

final class ShellInstance {
    final int token,entity;
    final long id;
    final String kind;
    final int faction,visual;
    int lod=-1;
    double rotorEpoch,rotorPhase;
    final BitSet lost;
    final ShellTemplate model;
    ShellGpu own;
    FarContact contact;
    FarProxyPosePacket latest;
    double tick;
    Vec3 previous;
    final Quaternionf start=new Quaternionf(),rotation=new Quaternionf();
    BlockPos compiled;
    boolean dirty,building,empty;
    ShellMesh pending;
    int revision;
    ShellInstance(ShellPacket p,ShellTemplate m){
        token=p.token;entity=p.entity;id=p.id;kind=p.kind;faction=p.faction;visual=p.visual;
        lost=p.lost;model=m;model.users++;dirty=!lost.isEmpty();
    }
    void pose(ClientLevel level,FarProxyPosePacket p){
        double now=level.getGameTime();
        if(latest!=null)rotorPhase=angle(now)%(Math.PI*10);
        rotorEpoch=now;
        previous=latest==null||latest.point().distanceToSqr(p.point())>128*128?p.point():position(now);
        if(latest==null)start.set(p.rotation());else start.set(orientation(now));
        latest=p;tick=now;
        if(model.shape!=null){
            var s=model.shape;
            if(contact==null){
                contact=new FarContact(id,kind,faction,p.point(),p.rotation(),p.velocity(),s.sx*.5f,s.sy*.5f,s.sz*.5f,(long)now);
                FarTargets.put(level,contact);
            }else contact.move(p.point(),p.rotation(),p.velocity(),(long)now);
        }
    }
    double angle(double now){
        return rotorPhase+Math.max(0,now-rotorEpoch)*.95*(latest.flags()>>>4)/15;
    }
    Vec3 position(double now){
        double dt=Math.max(0,Math.min(10,now-tick));
        var p=latest.point();var v=latest.velocity();
        double a=Math.min(1,dt/2.5);
        return new Vec3(previous.x+(p.x-previous.x)*a+v.x*dt,previous.y+(p.y-previous.y)*a+v.y*dt,
                        previous.z+(p.z-previous.z)*a+v.z*dt);
    }
    Quaternionf orientation(double now){
        return rotation.set(start).slerp(latest.rotation(),(float)Math.max(0,Math.min(1,(now-tick)/3)));
    }
    boolean ready(Minecraft mc,double distance){
        if(entity>=0)return ShellClient.queued.contains(entity)&&mc.level.getEntity(entity)!=null;
        if(!"vs".equals(kind))return false;
        int range=mc.options.getEffectiveRenderDistance()*16;
        if(distance>range*(double)range)return false;
        var ship=VsPhysics.clientShip(mc.level,id);
        if(ship==null)return false;
        if(compiled!=null&&compiled(mc,compiled))return true;
        compiled=null;
        var b=VsPhysics.localBounds(ship);
        if(b==null)return false;
        int nx=(int)Math.floor(b.maxX)>>4,nz=(int)Math.floor(b.maxZ)>>4;
        int min=Math.max(mc.level.getMinSection(),(int)Math.floor(b.minY)>>4);
        int max=Math.min(mc.level.getMaxSection()-1,(int)Math.floor(b.maxY)>>4);
        int probes=0;
        for(int x=(int)Math.floor(b.minX)>>4;x<=nx;x++)for(int z=(int)Math.floor(b.minZ)>>4;z<=nz;z++){
            if(++probes>512)return false;
            var chunk=mc.level.getChunkSource().getChunkNow(x,z);
            if(chunk==null)continue;
            for(int y=min;y<=max;y++){
                if(chunk.getSection(mc.level.getSectionIndexFromSectionY(y)).hasOnlyAir())continue;
                var p=new BlockPos(x<<4,y<<4,z<<4);
                if(mc.levelRenderer.isChunkCompiled(p)){compiled=p;return true;}
            }
        }
        return false;
    }
    private static boolean compiled(Minecraft mc,BlockPos p){
        var c=mc.level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return c!=null&&!c.getSection(mc.level.getSectionIndex(p.getY())).hasOnlyAir()&&mc.levelRenderer.isChunkCompiled(p);
    }
}
