package com.yourname.radaraddon.farshell;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionfc;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class ShellServer implements FarUnitProvider {
    private static final Map<ServerLevel,ShellWorld> worlds=new IdentityHashMap<>();
    private static final long LOGISTICS=0x4600000000000000L;
    private static final long MASK=0x00ffffffffffffffL;
    private ShellServer(){}
    static void init(){
        FarUnits.provider=new ShellServer();
        FarTargets.handler((l,id,at,power,flags)->{
            if((id&~MASK)==LOGISTICS)impact(l,id,at,power);
            else{
                var unit=com.yourname.radaraddon.campaign.CampaignRuntime.unit(l,id);
                if(unit!=null&&!unit.live()&&unit.alive())
                    com.yourname.radaraddon.campaign.CampaignCollision.commit(l,UUID.randomUUID(),unit,power*12,null,at);
            }
        });
    }
    static ShellWorld world(ServerLevel l){return worlds.computeIfAbsent(l,ShellWorld::new);}
    @SubscribeEvent public static void end(TickEvent.LevelTickEvent e){
        if(e.phase==TickEvent.Phase.END&&e.level instanceof ServerLevel l&&VsPhysics.isLiveLevel(l))world(l).tick();
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l&&e.getEntity() instanceof AbstractContraptionEntity a&&VsPhysics.isLiveLevel(l)){
            var entities=world(l).entities;
            if(entities.size()<FarTargets.LIMIT)entities.put(a.getId(),a);
        }
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l&&e.getEntity() instanceof AbstractContraptionEntity a){
            var w=worlds.get(l);
            if(w!=null)w.entities.remove(a.getId(),a);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){
        if(e.getLevel() instanceof ServerLevel l){
            ShellWorld w=worlds.remove(l);
            if(w!=null)w.close();
            com.yourname.radaraddon.campaign.CampaignFarShells.unload(l);
        }
    }
    @SubscribeEvent public static void place(BlockEvent.EntityPlaceEvent e){dirty(e);}
    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent e){dirty(e);}
    private static void dirty(BlockEvent e){
        if(!(e.getLevel() instanceof ServerLevel l)||!worlds.containsKey(l)||!VsPhysics.inShipyard(l,Vec3.atCenterOf(e.getPos())))return;
        Object ship=VsPhysics.shipAt(l,e.getPos());
        if(ship==null)return;
        var s=world(l).bodies.get(VsPhysics.shipId(ship));
        if(s!=null){s.lastProbe=0;s.scan=null;}
    }
    public static void publish(ServerLevel l,long id,String kind,int faction,ShellShape model,Vec3 pos,Quaternionfc q,Vec3 v){
        world(l).light(id,kind,faction,model,pos,q,v,-1,1);
    }
    /** Appearance only. The low nibble and the shape still belong to the damage ledger. */
    public static void appearance(ServerLevel l,long id,int visual,double spin){
        var w=worlds.get(l);
        var s=w==null?null:w.bodies.get(id);
        if(s==null)return;
        s.visual=visual;
        s.flags=(s.flags&15)|((int)Math.round(Math.max(0,Math.min(1,spin))*15)<<4);
    }
    public static void withdraw(ServerLevel l,long id){
        var w=worlds.get(l);
        if(w!=null)w.drop(id);
    }
    public static boolean near(ServerLevel l,Vec3 p,double radius){return world(l).near(p,radius);}
    public static int impact(ServerLevel l,long id,Vec3 at,float power){
        ShellBody s=world(l).bodies.get(id);
        if(s==null||s.target==null||s.shape==null||at==null||!Double.isFinite(at.lengthSqr())||!(power>0)||!Float.isFinite(power))return 0;
        int n=s.lost.cardinality();
        s.flags|=s.shape.damage(s.target.local(at),power,s.lost);
        if(n!=s.lost.cardinality()){
            s.revision++;
            ShellDamage.get(l).record(id,s.hash,s.lost);
        }
        if((id&~MASK)==LOGISTICS&&FarUnits.damage!=null)FarUnits.damage.hit(l,id&MASK,at,power,s.flags&7);
        return s.flags&7;
    }
    public void define(ServerLevel l,String key,Map<BlockPos,BlockState> cells){
        if(key==null||cells==null||key.isBlank()||world(l).models.size()>=256)return;
        ShellShape model=ShellShape.of(cells,null,null);
        if(model!=null)world(l).models.put(key,model);
    }
    public long update(ServerLevel l,long id,String name,Vec3 center,Quaternionfc q,Vec3 v,float hp,int entity,String type){
        if(id>MASK)return 0;
        var w=world(l);
        var model=w.models.get(name);
        if(model==null)return 0;
        long key=id|LOGISTICS;
        w.light(key,type,-1,model,center,q,v,entity,hp);
        return w.bodies.containsKey(key)?key:0;
    }
    public int disabled(ServerLevel l,long id){
        var body=world(l).bodies.get(id|LOGISTICS);
        return body==null?0:body.flags&7;
    }
    public void remove(ServerLevel l,long id){if(id>0&&id<=MASK)withdraw(l,id|LOGISTICS);}
}
