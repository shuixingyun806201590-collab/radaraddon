package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.radionet.AirSupportOps;
import com.yourname.radaraddon.radionet.AirSupportSortie;
import com.yourname.radaraddon.ai.tac.HeliDriver;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One sample of an existing campaign identity or an owned support vehicle.
 * Support ships keep their real navigation, appointments and lifecycle. Only encounters
 * with unloaded opponents use the virtual resolver, never two live bodies. */
public final class RemoteVehicle {
    public final String key;
    public final UUID owner;
    public final Vec3 pos;
    public final int type;
    public final long hull;
    public final AirSupportSortie flight;
    private final CampaignUnit unit;
    private final boolean armed;
    private RemoteVehicle(String key,UUID owner,Vec3 pos,int type,long hull,AirSupportSortie flight,CampaignUnit unit,boolean armed){
        this.armed=armed;
        this.key=key;this.owner=owner;this.pos=pos;this.type=type;this.hull=hull;this.flight=flight;this.unit=unit;
    }
    private static final int[] EMPTY=new int[0];
    public static Map<String,RemoteVehicle> collect(ServerLevel l,CampaignSavedData d){
        Map<String,RemoteVehicle> out=new LinkedHashMap<>();
        Set<Long> used=new HashSet<>();
        FriendlyArmor.remoteTanks(l,t->{
            Vec3 p=VsPhysics.worldPos(VsPhysics.loadedShipById(l,t.ship));
            if(!CampaignIntel.inWorld(p) || t.owner==null || !used.add(t.ship))return;
            String key="T"+t.token;
            out.put(key,new RemoteVehicle(key,t.owner,p,RemoteBattle.TANK,t.ship,null,null,!t.cease && t.service.canFire()));
        });
        FriendlyArmor.remoteFront(l,v->{
            Vec3 p=VsPhysics.worldPos(VsPhysics.loadedShipById(l,v.id));
            if(!CampaignIntel.inWorld(p) || !used.add(v.id))return;
            String key="N"+v.token;
            out.put(key,new RemoteVehicle(key,null,p,RemoteBattle.TANK,v.id,null,null,v.service.canFire()));
        });
        for(var s:AirSupportOps.all()){
            if(s.selftest || s.driver!=2 || s.state!=AirSupportSortie.LOITER || s.owner==null
                    || s.shipId<=0 || !l.dimension().equals(s.dim))continue;
            var support=HeliDriver.supportOf(s.shipId);
            if(support==null)continue;
            var pilot=HeliDriver.pilot(s.shipId);
            if(pilot==null)continue;
            Vec3 p=VsPhysics.worldPos(VsPhysics.loadedShipById(l,s.shipId));
            if(!CampaignIntel.inWorld(p) || !used.add(s.shipId))continue;
            String key="R"+s.id;
            out.put(key,new RemoteVehicle(key,s.owner,p,pilot.transport()?RemoteBattle.LIFT:RemoteBattle.HELI,s.shipId,s,null,s.gunship() && pilot.remoteReady()));
        }
        var campaignUnits=new ArrayList<>(d.units.values());
        var convoys=CampaignConvoyData.get(l);
        if(!convoys.readOnly())for(var column:convoys.convoys)for(var truck:column.vehicles)
            if(truck.build==null && ("VIRTUAL".equals(truck.phase) || "LIVE".equals(truck.phase)))campaignUnits.add(truck.unit);
        for(var u:campaignUnits){
            if(!u.alive() || u.awaitingLift || u.shell || !CampaignIntel.inWorld(u.pos))continue;
            int type=switch(u.kind){
                case ARMOR -> CampaignGroundTanks.owns(d,u)?RemoteBattle.TANK:-1;
                case HELI -> RemoteBattle.HELI;
                case TRUCK -> RemoteBattle.TRUCK;
                default -> -1;
            };
            if(type<0 || (!u.live() && (u.shipId!=0 || !"VIRTUAL".equals(u.representation))))continue;
            if(u.live() && !used.add(u.shipId))continue;
            String key="V"+u.id;
            out.put(key,new RemoteVehicle(key,null,u.pos,type,u.shipId,null,u,
                    u.kind!=CampaignKind.ARMOR || !(CampaignSiegeTanks.standDown(u) || CampaignContestGround.standDown(d,u))));
        }
        return out;
    }
    public static double surface(ServerLevel l,Vec3 p){
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk!=null)return chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        var tile=com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.lookup(l,x>>4,z>>4);
        return tile==null?p.y:tile.maxHeight()+1;
    }
    public long stamp(){return flight==null?hull:flight.startTick;}
    public boolean matches(CompoundTag row){
        return owner!=null && row.hasUUID("owner") && owner.equals(row.getUUID("owner"))
                && key.equals(row.getString("carrier76")) && row.getLong("hull76")==hull && row.getLong("stamp76")==stamp();
    }
    public String move(net.minecraft.server.level.ServerPlayer player,double x,double z){
        return flight==null?"§e没有运输机":AirTaxi.navigate(player,flight,"advance",x,z,Set.of(),false);
    }
    public RemoteBattle sample(long tick){
        boolean ready=armed && tick%100==7 && (unit==null || unit.armed());
        var frame=new RemoteBattle(key,owner,type,hull>0,pos.x,pos.y,pos.z,ready,0,EMPTY,EMPTY);
        if(flight!=null && type==RemoteBattle.HELI && ready)frame.flightStore(target->{
            var pilot=HeliDriver.pilot(hull);
            return pilot!=null && flight.shipId==hull && flight.state==AirSupportSortie.LOITER
                    && pilot.remoteShot(target.type!=RemoteBattle.FOOT);
        });
        return frame;
    }
    public void apply(ServerLevel l,CampaignSavedData d,RemoteBattle frame){
        if(unit!=null){
            if(!unit.alive() || unit.shipId!=hull)return;
            if(frame.fired && unit.ammo>0){unit.ammo--;d.setDirty();}
            double unattended=frame.loss;
            for(var entry:frame.credit.entrySet()){
                if(!unit.alive())break;
                CampaignCombat.damage(l,unit,entry.getValue(),entry.getKey());
                unattended-=entry.getValue();
            }
            if(unattended>1e-6 && unit.alive())CampaignCombat.damage(l,unit,unattended,null);
        }else if(frame.loss>0 && hull>0){
            AiCombatMass.remoteLoss(l,hull,frame.loss/(type==RemoteBattle.TANK?150:120));
        }
    }
}
