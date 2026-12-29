package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.yourname.radaraddon.ai.ground.body.*;
import com.yourname.radaraddon.farshell.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.util.*;

/** Maps campaign contacts to blueprint coordinates. A pooled ship id is never a damage key. */
public final class CampaignFarShells {
    private static final Map<ServerLevel,CampaignFarShells> worlds=new IdentityHashMap<>();
    private final Map<String,ShellShape> models=new HashMap<>();
    private final Map<Long,BlockPos> origins=new HashMap<>();
    private final Map<Long,BitSet> detached=new HashMap<>();
    private final Map<Long,Integer> live=new HashMap<>();
    public static int realFlags(ServerLevel l,long ship){
        var w=worlds.get(l);
        return w==null?0:w.live.getOrDefault(ship,0);
    }
    private final Map<Long,Integer> faults=new HashMap<>();
    private CampaignFarShells(){}
    private static CampaignFarShells world(ServerLevel l){return worlds.computeIfAbsent(l,k->new CampaignFarShells());}
    public static void unload(ServerLevel l){worlds.remove(l);}
    public static void visit(ServerLevel l){
        if(!CampaignRuntime.enabled(l))return;
        for(var u:CampaignSavedData.get(l).units.values()){
            if(u.kind!=CampaignKind.SHIP&&u.kind!=CampaignKind.ARMOR)continue;
            if(!visible(l,u))continue;
            if(u.kind==CampaignKind.SHIP){
                var shape=ship(l,u);
                if(shape!=null)ShellServer.publish(l,u.contact,u.kind.name(),u.faction,shape,u.pos,
                        new Quaternionf(CampaignShell.hull(u)),u.vel.scale(.05));
            }else ground(l,u,u.farHeading);
        }
        var data=CampaignConvoyData.get(l);
        if(!data.readOnly())for(var c:data.convoys)for(var v:c.vehicles){
            if(v.build!=null||!"VIRTUAL".equals(v.phase)||!visible(l,v.unit)||c.x.length==0)continue;
            var d=c.point(v.sample+8).subtract(c.point(v.sample));
            ground(l,v.unit,Math.toDegrees(Math.atan2(-d.x,d.z)));
        }
    }
    private static boolean visible(ServerLevel l,CampaignUnit u){
        if(!u.alive()||u.live()||u.awaitingLift||u.shipId!=0||u.gvBuild!=0){
            ShellServer.withdraw(l,u.contact);
            return false;
        }
        return ShellServer.near(l,u.pos,2010);
    }
    private static GroundBlueprint blueprint(ServerLevel l,CampaignUnit u){
        return GroundTankSpawner.blueprint(l,u.kind==CampaignKind.TRUCK?"truck":CampaignGroundTanks.hullModel(u));
    }
    private static ShellShape groundShape(ServerLevel l,GroundBlueprint bp){
        if(bp==null)return null;
        return world(l).models.computeIfAbsent("ground/"+bp.name,k->{
            var cells=new HashMap<BlockPos,BlockState>();
            for(int i=0;i<bp.positions.size();i++)if(!bp.states.get(i).isAir())cells.put(bp.positions.get(i),bp.states.get(i));
            return ShellShape.of(cells,bp.core,bp.mount);
        });
    }
    private static void ground(ServerLevel l,CampaignUnit u,double heading){
        var bp=blueprint(l,u);
        var model=groundShape(l,bp);
        if(model==null)return;
        var q=new Quaternionf().rotationY((float)Math.toRadians(bp.localHeading()-heading));
        Vec3 at=u.pos.add(0,model.sy*.5,0);
        ShellServer.publish(l,u.contact,u.kind.name(),u.faction,model,at,q,u.vel.scale(.05));
        if(u.kind==CampaignKind.ARMOR && CampaignGroundTanks.usesLegacyWreck(u))
            ShellServer.appearance(l,u.contact,GroundImage.TANK,0);
    }
    private static ShellShape ship(ServerLevel l,CampaignUnit u){
        return world(l).models.computeIfAbsent("sea/"+u.blueprint,k->{
            var t=CampaignBodies.spawnable(u.blueprint);
            if(t==null||AIServer.SCHEMATICS_MANAGER==null)return null;
            var src=AIServer.SCHEMATICS_MANAGER.getLoaded(new SchematicKey(t.namespace,t.name));
            if(src==null)return null;
            var tag=src.serialize();
            var blocks=tag.getCompound("block_data");
            var pal=tag.getCompound("offset_palette");
            var cells=new HashMap<BlockPos,BlockState>();
            var lookup=l.holderLookup(Registries.BLOCK);
            for(String key:blocks.getAllKeys()){
                if(!blocks.contains(key,10))continue;
                var b=blocks.getCompound(key);
                var state=NbtUtils.readBlockState(lookup,pal.getCompound(Integer.toString(b.getInt("paletteId"))));
                if(!state.isAir())cells.put(BlockPos.of(b.getLong("pos")),state);
            }
            return ShellShape.of(cells,null,null);
        });
    }
    static int flags(ServerLevel l,CampaignUnit u){
        return world(l).faults.computeIfAbsent(u.contact,id->{
            ShellShape m=u.kind==CampaignKind.SHIP?ship(l,u):groundShape(l,blueprint(l,u));
            return m==null?0:m.flags(ShellDamage.get(l).read(id,m.hash));
        });
    }
    static void hit(ServerLevel l,CampaignUnit u,int flags){
        if(flags!=0)world(l).faults.merge(u.contact,flags,(a,b)->a|b);
        if((flags&FarUnits.STOPPED)!=0)u.vel=Vec3.ZERO;
    }
    static void retire(ServerLevel l,CampaignUnit u){
        ShellServer.withdraw(l,u.contact);
        world(l).faults.remove(u.contact);
        world(l).live.remove(u.shipId);
        world(l).origins.remove(u.contact);
        world(l).detached.remove(u.contact);
        ShellDamage.get(l).retire(u.contact);
    }
    /** Called before CBC lifts the barrel. A negative result defers assembly on the same hull. */
    public static int prepare(ServerLevel l,long contact,GroundBlueprint bp,long sid,BlockPos anchor){
        if(contact<=0||bp.stalker())return 0;
        var model=groundShape(l,bp);
        if(model==null)return ShellDamage.get(l).contains(contact)?-1:0;
        var lost=ShellDamage.get(l).read(contact,model.hash);
        if(lost.isEmpty())return 0;
        if(anchor==null)return -1;
        var offset=anchor.subtract(bp.rcws()?bp.mount:bp.unarmed()?bp.core:bp.tel);
        var ship=VsPhysics.shipById(l,sid);
        if(ship==null||!(VsPhysics.shipLevel(l,ship) instanceof ServerLevel yard)||!erase(yard,model,offset,lost))return -1;
        return model.flags(lost);
    }
    // Preflight every missing cell before the first write. Repeating after a late block update is safe.
    private static boolean erase(ServerLevel yard,ShellShape m,BlockPos offset,BitSet lost){
        if(lost.length()>m.xyz.length)return false;
        for(int i=lost.nextSetBit(0);i>=0;i=lost.nextSetBit(i+1))
            if(!loaded(yard,m.position(i).offset(offset)))return false;
        for(int i=lost.nextSetBit(0);i>=0;i=lost.nextSetBit(i+1)){
            BlockPos p=m.position(i).offset(offset);
            if(!yard.getBlockState(p).isAir())yard.setBlock(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS);
            if(!yard.getBlockState(p).isAir())return false;
        }
        return true;
    }
    static boolean loadedFootprint(ServerLevel level,int x,int z,int pad){
        for(int a=(x-pad)>>4;a<=(x+pad)>>4;a++)for(int b=(z-pad)>>4;b<=(z+pad)>>4;b++)
            if(level.getChunkSource().getChunkNow(a,b)==null)return false;
        return true;
    }
    private static boolean loaded(ServerLevel yard,BlockPos p){
        return yard.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;
    }
    static boolean bind(ServerLevel l,CampaignUnit u,long anchor){return attach(l,u,anchor,false);}
    static boolean resume(ServerLevel l,CampaignUnit u,long anchor){
        return u.shipId>0&&(u.farVerifiedShip==u.shipId||attach(l,u,anchor,true));
    }
    private static boolean attach(ServerLevel l,CampaignUnit u,long anchor,boolean reload){
        if(u.shipId<=0)return false;
        if(!sync(l,u,anchor,true,reload))return false;
        u.farVerifiedShip=u.shipId;
        ShellServer.withdraw(l,u.contact);
        int bits=flags(l,u);
        if(bits!=0)world(l).live.put(u.shipId,bits);
        else world(l).live.remove(u.shipId);
        if((bits&1)!=0&&u.kind==CampaignKind.ARMOR)
            com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.setAttackEnabled(l,u.shipId,false);
        return true;
    }
    static boolean capture(ServerLevel l,CampaignUnit u,long anchor){return sync(l,u,anchor,false,false);}
    private static boolean sync(ServerLevel l,CampaignUnit u,long anchor,boolean bind,boolean reload){
        boolean sea=u.kind==CampaignKind.SHIP;
        var bp=sea?null:blueprint(l,u);
        if(bp!=null&&bp.stalker())return true;
        var m=sea?ship(l,u):groundShape(l,bp);
        if(m==null)return !ShellDamage.get(l).contains(u.contact);
        var ship=VsPhysics.shipById(l,u.shipId);
        if(ship==null||!(VsPhysics.shipLevel(l,ship) instanceof ServerLevel yard))return false;
        var w=world(l);
        var origin=w.origins.get(u.contact);
        if(origin==null||bind){
            if(sea&&u.farOriginShip==u.shipId){
                origin=BlockPos.of(u.farOrigin);
            }else if(sea){
                var bounds=VsPhysics.localBounds(ship);
                if(bounds==null)return false;
                origin=BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ).subtract(m.min);
            }else{
                if(anchor==0)return reload&&!ShellDamage.get(l).contains(u.contact);
                origin=BlockPos.of(anchor).subtract(bp.rcws()?bp.mount:bp.unarmed()?bp.core:bp.tel);
            }
        }
        var ledger=ShellDamage.get(l);
        var lost=ledger.read(u.contact,m.hash);
        var hidden=bind?new BitSet():w.detached.get(u.contact);
        for(int i=0;i<m.xyz.length;i++){
            if(lost.get(i))continue;
            var p=m.position(i);
            if(!bind&&hidden!=null&&hidden.get(i))continue;
            // On reload a surviving assembled gun is not in the shipyard palette.
            if(!bind&&hidden==null&&!sea&&!bp.rcws()&&!bp.unarmed()&&p.getY()>bp.tel.getY())continue;
            var pos=p.offset(origin);
            if(!loaded(yard,pos))return false;
            if(yard.getBlockState(pos).isAir()){
                if(bind)hidden.set(i);else lost.set(i);
            }
        }
        if(bind){
            if(!erase(yard,m,origin,lost))return false;
            if(sea){u.farOrigin=origin.asLong();u.farOriginShip=u.shipId;}
            w.origins.put(u.contact,origin);
            // On reload, don't classify new holes made in live combat as detached CBC components.
            if(!reload)w.detached.put(u.contact,hidden);
        }
        else{
            ledger.record(u.contact,m.hash,lost);
            w.faults.put(u.contact,m.flags(lost));
            w.live.remove(u.shipId);
            u.farVerifiedShip=u.farOriginShip=0;
            w.origins.remove(u.contact);w.detached.remove(u.contact);
        }
        return true;
    }
}
