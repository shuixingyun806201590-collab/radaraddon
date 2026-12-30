package com.yourname.radaraddon.weaponecho;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.net.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Bounded cosmetic notifications only. Never changes affected blocks/entities. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FarExplosionEcho {
    private static final Map<ServerLevel,ExplosionEchoWorld> WORLDS=new IdentityHashMap<>();
    private static final UUID ZERO=new UUID(0,0);
    private static ExplosionEchoFields fields;
    private static boolean failed;
    private FarExplosionEcho(){}
    private static ExplosionEchoWorld world(ServerLevel l){
        var w=WORLDS.computeIfAbsent(l,k->new ExplosionEchoWorld());long now=l.getGameTime();
        if(w.tick!=now){w.tick=now;w.logical.clear();}return w;
    }
    public static void noteLogical(ServerLevel l,UUID id,Vec3 p){
        if(p==null||!VsPhysics.isLiveLevel(l))return;
        var w=world(l);
        if(w.logical.size()<256)w.logical.add(new MunitionEventPacket(l.dimension().location(),l.getGameTime(),id,0,(byte)1,p.x,p.y,p.z,0));
    }
    private static boolean duplicate(ExplosionEchoWorld w,MunitionEventPacket p){
        for(var q:w.logical){double x=p.x()-q.x(),y=p.y()-q.y(),z=p.z()-q.z();
            if(q.tick()==p.tick()&&x*x+y*y+z*z<=1)return true;}
        return false;
    }
    @SubscribeEvent public static void detonate(ExplosionEvent.Detonate event){
        if(event.getExplosion() instanceof com.yourname.radaraddon.destruction.DestructionExplosion e && e.customFeedback)return;
        if(failed||!(event.getLevel() instanceof ServerLevel l)||!VsPhysics.isLiveLevel(l))return;
        try{
            if(fields==null)fields=new ExplosionEchoFields();
            var explosion=event.getExplosion();
            Vec3 p=explosion.getPosition();
            float radius=fields.radius.getFloat(explosion);
            BlockPos cell=BlockPos.containing(p);
            if(VsPhysics.isShipyardBlock(l,cell)){
                Object ship=VsPhysics.shipAt(l,cell);if(ship==null)return;
                p=VsPhysics.pointToWorld(ship,p,false);if(p==null)return;
            }
            var source=explosion.getDirectSourceEntity();
            var packet=new MunitionEventPacket(l.dimension().location(),l.getGameTime(),source==null?ZERO:source.getUUID(),-1,(byte)1,p.x,p.y,p.z,radius);
            var w=world(l);if(!packet.valid()||duplicate(w,packet))return;
            var owner = explosion.getIndirectSourceEntity();
            UUID ownerId = owner == null ? null : owner.getUUID();
            if(w.pending.size()<16){w.owners[w.pending.size()]=ownerId; w.pending.add(packet);return;}
            int smallest=0;for(int i=1;i<w.pending.size();i++)if(w.pending.get(i).radius()<w.pending.get(smallest).radius())smallest=i;
            w.overflow++;if(radius>w.pending.get(smallest).radius()){w.pending.set(smallest,packet); w.owners[smallest]=ownerId;}
        }catch(ReflectiveOperationException|RuntimeException ex){
            failed=true;RadarAddonMod.LOGGER.warn("[HSE-VIS-2] explosion echo disabled: field access failed",ex);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void flush(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.level instanceof ServerLevel l))return;
        var w=WORLDS.get(l);if(w==null||w.pending.isEmpty())return;
        for(int i=0;i<w.pending.size();i++) {
            var packet=w.pending.get(i);
            if(!duplicate(w,packet)) MunitionNetwork.sendEvent(l,w.owners[i],packet);
            w.owners[i]=null;
        }
        w.pending.clear();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel l)WORLDS.remove(l);}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){WORLDS.clear();}
}
