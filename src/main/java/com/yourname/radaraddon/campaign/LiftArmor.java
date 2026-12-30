package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.radionet.AirSupportIdentity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.ServerShip;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** The transport relinquishes the cargo on release. Only this manifest may hand the
 * native hull to the ground controller, and only after its rocket chute has cut. */
final class LiftArmor {
    final UUID token;
    final String model,team;
    final boolean front;
    Vec3 position;
    long ship;
    double yaw;
    BlockPos pack,tel;
    transient GroundTankBuild build;
    transient GroundCoreBlockEntity cachedCore;
    transient int missing;
    boolean cancelled;

    LiftArmor(UUID token,String model,String team,boolean front,Vec3 position){
        this.token=token;this.model=model;this.team=team;this.front=front;this.position=position;
    }

    private static void refused(LiftCargo c,String model,Vec3 at,long now,String reason){
        if(now<c.nextDropNotice)return;
        c.nextDropNotice=now+100;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[CampaignLift] 拒投 model={} 落区={} 试投={} 原因={}",
                model.toUpperCase(java.util.Locale.ROOT),c.pad,at,reason);
    }

    static boolean start(ServerLevel l,LiftCargo c,Vec3 release,String model,String team,boolean front,double yaw,long now,long transportId){
        if(c.people!=0 || c.armor!=null || (c.state!=ABOARD && c.state!=FALLING)
                || !armorModel(model) || (front && !"n54".equals(model)) || (team!=null && team.isBlank()))return false;
        Vec3 at=ArmorDelivery.releaseOver(l,model,release.x,release.z,release.y,transportId,
                reason->refused(c,model,release,now,reason));
        if(at==null)return false;
        var a=new LiftArmor(UUID.randomUUID(),model,team,front,at);
        a.yaw=yaw;
        a.build=GroundTankSpawner.airlift(l,model,at,yaw,team,a.token);
        if(a.build==null){refused(c,model,at,now,"载具装配请求失败");return false;}
        a.ship=GroundTankSpawner.shipId(a.build);
        c.release(at,now);
        c.armor=a;
        a.renew(l);
        return true;
    }
    void keep(ServerLevel l){renew(l);}
    private GroundCoreBlockEntity core(ServerLevel l){
        if(cachedCore==null || cachedCore.isRemoved() || !(cachedCore.getLevel() instanceof ServerLevel yard)
                || !CampaignChunks.loaded(yard,cachedCore.getBlockPos()) || VsPhysics.shipId(VsPhysics.shipAt(yard,cachedCore.getBlockPos()))!=ship)
            cachedCore=FriendlyArmor.findCore(l,ship);
        return cachedCore;
    }
    boolean intact(ServerLevel l){
        var hull=owned(l);
        if(hull==null || !matches(hull))return false;
        var core=core(l);
        return core!=null && !core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD);
    }
    private void renew(ServerLevel l){
        AmmoChunkLeases.request(l,token,new ChunkPos(BlockPos.containing(position)),LeasePurpose.OBSERVATION,3);
    }
    private ServerShip owned(ServerLevel l){
        if(ship<=0 || TaovAiBridge.availableNow().contains(ship)
                || !(VsPhysics.loadedShipById(l,ship) instanceof ServerShip s)
                || !("ai_lift_"+token).equals(s.getSlug()) || VsPhysics.knownElsewhere(l,s))return null;
        return s;
    }
    private boolean matches(ServerShip s){
        var info=AIBlockNetwork.getOrCreate(s).getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        return info!=null && "radaraddon".equals(info.namespace) && model.equalsIgnoreCase(info.name)
                && (team==null?!info.isFriendly && !info.hired && "gv_ground".equals(info.team)
                        :AirSupportIdentity.ok(team,info.team,info.allies,info.hired,info.isFriendly));
    }
    void fallback(ServerLevel l,LiftCargo c,long now,String reason){
        // Retire our own provisional hull before returning the same receipt to the ground system.
        if(!dispose(l))return;
        c.armor=null;
        c.ground(now,reason);
    }
    void lose(ServerLevel l,LiftCargo c,long now){
        c.state=LOST;c.landing=now;
        dispose(l);
        cancelled=false; // keep the loss receipt for the original slot
    }
    // A failed or cancelled assembly must not release a later occupant of a reused pool slot.
    boolean dispose(ServerLevel l){
        cancelled=true;
        if(build!=null){
            if(!GroundTankSpawner.done(build))return false;
            ship=GroundTankSpawner.shipId(build);build=null;
        }
        var hull=owned(l);
        if(hull!=null){
            if(pack!=null && VsPhysics.shipLevel(l,hull) instanceof ServerLevel yard && CampaignChunks.loaded(yard,pack)
                    && VsPhysics.shipId(VsPhysics.shipAt(yard,pack))==ship)ArmorDelivery.remove(yard,pack);
            GroundGuardCombat.buildFinished(l,ship,null,false);
            hull.setSlug("ai_"+ship);
            TaovAiBridge.release(ship);
        }
        AmmoChunkLeases.release(l,token);
        return true;
    }
    static void tick(ServerLevel l,LiftCargo c,long now){
        var a=c.armor;
        if(a==null || c.state!=FALLING)return;
        if(now%10==0)a.renew(l);
        if(a.build!=null){
            a.ship=GroundTankSpawner.shipId(a.build);
            if(!GroundTankSpawner.done(a.build))return;
            if(!GroundTankSpawner.ok(a.build)){a.fallback(l,c,now,"build_failed");return;}
            a.tel=GroundTankSpawner.telYard(a.build);
            a.build=null;
        }
        // Resume a pending assembly after a save or a temporary pool miss.
        if(a.ship<=0){
            if(++a.missing>200){a.fallback(l,c,now,"build_unavailable");return;}
            if(a.missing%10==1)a.build=GroundTankSpawner.airlift(l,a.model,a.position,a.yaw,a.team,a.token);
            return;
        }
        var hull=a.owned(l);
        if(hull==null || !a.matches(hull)){
            if(++a.missing>200)a.lose(l,c,now);
            return;
        }
        Vec3 pos=VsPhysics.worldPos(hull);
        if(pos==null || !CampaignIntel.inWorld(pos) || !Double.isFinite(pos.y) || pos.y<l.getMinBuildHeight()-16){
            a.lose(l,c,now);return;
        }
        a.position=pos;
        if(a.pack!=null && now%4!=0)return;
        var core=a.core(l);
        if(core==null){
            if(++a.missing>50)a.lose(l,c,now);
            return;
        }
        if(core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD)){
            a.lose(l,c,now);return;
        }
        a.missing=0;
        if(a.pack==null){
            a.pack=ArmorDelivery.open(l,hull);
            if(a.pack==null){a.fallback(l,c,now,"chute_failed");return;}
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[CampaignLift] {} ship {} opened rocket parachute",a.model,a.ship);
        }else if(ArmorDelivery.landed(l,hull,a.pack)){
            c.state=LANDED;c.landing=now;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[CampaignLift] {} ship {} touched down at {}",a.model,a.ship,pos);
        }else if(now-c.released>3600)a.fallback(l,c,now,"landing_timeout");
    }

    boolean handoff(ServerLevel l,CampaignSavedData d,CampaignUnit unit){
        var hull=owned(l);
        if(front || hull==null || !matches(hull) || unit.shipId!=0 || !unit.awaitingLift
                || !model.equals(CampaignGroundTanks.hullModel(unit)))return false;
        var core=core(l);
        if(core==null || core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))return false;
        hull.setSlug("ai_"+ship);
        unit.shipId=ship;unit.representation="LIVE";unit.gvBuild=0;
        unit.gvTel=tel==null?0:tel.asLong();unit.hullBlocks=100;
        unit.pos=position;unit.awaitingLift=false;
        d.shipsChanged();d.setDirty();
        AmmoChunkLeases.release(l,token);
        return true;
    }
    FrontTank takeFront(ServerLevel l,UUID owner){
        var hull=owned(l);
        if(!front || owner==null || hull==null || !matches(hull))return null;
        var core=core(l);
        if(core==null || core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))return null;
        var v=new FrontTank(token,team!=null,owner,team==null?"gv_ground":team);
        v.id=ship;v.fielded=true;v.core=core;
        var tag=core.getPersistentData();
        tag.putUUID("FrontSpawn",token);
        if(v.home){
            tag.putUUID("SupportOwner",owner);tag.putUUID("SupportOrder",token);
            tag.putLong("SupportHull",ship);tag.putString("SupportTeam",team);tag.putString("SupportModel",model);
        }
        core.setChanged();hull.setSlug("ai_front_"+token);
        return v;
    }
    CompoundTag tag(){
        var t=new CompoundTag();t.putUUID("token",token);t.putString("model",model);
        if(team!=null)t.putString("team",team);
        t.putBoolean("front",front);t.putBoolean("cancelled",cancelled);
        t.putDouble("yaw",yaw);
        t.putLong("ship",build==null?ship:GroundTankSpawner.shipId(build));
        if(pack!=null)t.putLong("pack",pack.asLong());
        if(tel!=null)t.putLong("tel",tel.asLong());
        CampaignUnit.vector(t,"world",position);
        return t;
    }
    static LiftArmor load(CompoundTag t){
        String model=t.getString("model");
        Vec3 pos=CampaignUnit.vector(t,"world");
        if(!armorModel(model)||!t.hasUUID("token")||!CampaignIntel.inWorld(pos)||!Double.isFinite(pos.y))return null;
        var a=new LiftArmor(t.getUUID("token"),model,t.contains("team")?t.getString("team"):null,t.getBoolean("front"),pos);
        a.yaw=t.getDouble("yaw");
        if(!Double.isFinite(a.yaw))return null;
        a.ship=t.getLong("ship");a.cancelled=t.getBoolean("cancelled");
        if(t.contains("pack"))a.pack=BlockPos.of(t.getLong("pack"));
        if(t.contains("tel"))a.tel=BlockPos.of(t.getLong("tel"));
        return a;
    }
}
