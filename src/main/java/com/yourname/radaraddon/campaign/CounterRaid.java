package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One relief/attack corridor per mainland. Simulation ticks for combat, wall time for the ceasefire. */
public final class CounterRaid {
    private static final int TEMP=15;
    final int[] losses=new int[64];
    int target=-1,remaining=-1;
    long ceasefire,next,decay,reinforceAt;
    UUID column;
    boolean defending(int town){return town>=0 && town==target && remaining>=0;}
    void save(CompoundTag t){
        var r=new CompoundTag();
        r.putIntArray("losses",losses);r.putLong("peace",ceasefire);r.putLong("decay",decay);
        r.putLong("reinforceAt",reinforceAt);r.putLong("retry",next);r.putInt("town",target);r.putInt("left",remaining);
        if(column!=null)r.putUUID("route",column);
        t.put("response74",r);
    }
    void load(CompoundTag t){
        if(!t.contains("response74"))return;
        var r=t.getCompound("response74");var a=r.getIntArray("losses");
        System.arraycopy(a,0,losses,0,Math.min(a.length,losses.length));
        ceasefire=r.getLong("peace");decay=r.getLong("decay");next=r.getLong("retry");reinforceAt=r.getLong("reinforceAt");
        int k=r.getInt("town");
        if(k>=0 && k<64){
            target=k;remaining=Math.max(-1,Math.min(1800,r.getInt("left")));
            if(r.hasUUID("route"))column=r.getUUID("route");
        }
    }
    static int district(CampaignCityData cd,int zone,Vec3 p){
        int found=-1;double best=Double.MAX_VALUE;
        for(int i=zone;i>=0 && i<Math.min(64,cd.state.length);i+=CampaignCityData.ZONES)if(cd.vertex(i)){
            double d=Math.hypot(cd.x[i]-p.x,cd.z[i]-p.z);
            if(d<best){found=i;best=d;}
        }
        return found;
    }
    public static void casualty(ServerLevel l,Vec3 p){
        if(l.dimension()!=net.minecraft.world.level.Level.OVERWORLD)return;
        var sd=CampaignSiegeData.get(l);
        if(sd.taken.isEmpty())return;
        var cd=CampaignCityData.get(l);
        var d=CampaignSavedData.get(l);
        for(int z=0;z<d.regions.size();z++)if(d.regions.get(z).contains(p.x,p.z)){
            int k=district(cd,z,p);
            if(k>=0 && sd.taken.contains(k)){
                sd.raid.losses[k]=Math.min(200,sd.raid.losses[k]+1);sd.setDirty();
            }
            break;
        }
    }
    private static void offline(ServerLevel l,CampaignSavedData d,CampaignNode n){
        n.disabled=true;n.recoverAt=Long.MAX_VALUE;n.relief=-1;n.lockShip=0;
        for(var u:new ArrayList<>(d.units.values()))if(u.node==n.id && !u.retired && !u.kind.mobile() && !CampaignSiegeTanks.siege(u)){
            u.hp=0;u.destroyed=true;u.retired=true;CampaignBases.destroy(l,d,u);
        }
        d.setDirty();
    }
    private void ownership(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignSiegeData sd){
        var temp=d.nodes.get(TEMP);
        if(temp!=null && temp.temporary && (target<0 || remaining>=0 && temp.disabled)){
            if(!temp.disabled || temp.recoverAt!=Long.MAX_VALUE)offline(l,d,temp);
            if(temp.blocks.isEmpty()){d.nodes.remove(TEMP);d.setDirty();}
        }
        for(var n:d.nodes.values()){
            if(n.temporary || !(n.coastal() || CampaignPacCycle.manages(n)))continue;
            if(n.occupied>=0){
                if(sd.territory.controls(n.zone,n.occupied,n.pos) || !n.blocks.isEmpty())continue;
                n.occupied=-1;n.disabled=false;n.placed=false;n.placing=false;n.pacRepairAt=n.pacEmptyAt=-1;
                CampaignRuntime.createComponents(l,d,n);d.setDirty();
            }else if(!n.placing){
                int k=district(cd,n.zone,n.pos);
                if(k>=0 && sd.territory.controls(n.zone,k,n.pos)){n.occupied=k;offline(l,d,n);}
            }
        }
    }
    void tick(ServerLevel l,CampaignSavedData d,CampaignCityData cd,CampaignSiegeData sd){
        if(CampaignPacTest.active(d))return;
        ownership(l,d,cd,sd);
        if(d.clock>=decay){
            for(int i=0;i<64;i++)losses[i]=Math.max(0,losses[i]-1);
            decay=d.clock+1200;sd.setDirty();
        }
        if(target>=cd.state.length || target>=0 && !cd.vertex(target)){clear(sd,false,d.clock);return;}
        if(target>=0){
            if(remaining>=0)return;
            CampaignConvoy found=null;
            for(var c:CampaignConvoyData.get(l).convoys)if(c.id.equals(column))found=c;
            var base=d.nodes.get(TEMP);
            if(!sd.taken.contains(target) || d.clock>=next){
                if(found!=null)ReliefColumn.retire(found);
                clear(sd,false,d.clock);return;
            }
            if(found==null || found.alive()==0){
                // Convoys may be pruned before this tick. Keep the same raid and its
                // original timeout while a surviving temporary base musters a replacement.
                if(base==null || !base.temporary || base.disabled || base.pacRepairAt>=0){
                    clear(sd,false,d.clock);return;
                }
                if(reinforceAt==0){reinforceAt=d.clock+6000;sd.setDirty();}
                if(d.clock>=reinforceAt && CampaignBudget.room()){
                    var reserve=ReliefColumn.send(l,d,base.zone,new Vec3(cd.x[target],0,cd.z[target]),-2,300);
                    if(reserve!=null){column=reserve.id;reinforceAt=0;}
                    else reinforceAt=d.clock+1200;
                    sd.setDirty();
                }
                return;
            }
            if(ReliefColumn.reached(found,new Vec3(cd.x[target],0,cd.z[target]),300)){
                ReliefColumn.retire(found);remaining=1800;sd.setDirty();
            }
            return;
        }
        if(d.clock<next || System.currentTimeMillis()<ceasefire || d.nodes.containsKey(TEMP)
                || !sd.siege.isEmpty() || sd.taken.isEmpty() || !CampaignBudget.room())return;
        next=d.clock+1200;
        int pick=-1,best=7;
        for(int k:sd.taken)if(k>=0 && k<64 && k<cd.state.length && losses[k]>best && CampaignCityBuild.operational(cd,k)){
            int z=CampaignCitySiege.zoneOf(k);
            if(z>=d.regions.size())continue;
            for(var p:l.players())if(!p.isSpectator() && p.isAlive() && d.regions.get(z).contains(p.getX(),p.getZ())){
                best=losses[k];pick=k;break;
            }
        }
        if(pick<0)return;
        int z=CampaignCitySiege.zoneOf(pick);
        Vec3 center=new Vec3(cd.x[pick],0,cd.z[pick]);
        var c=ReliefColumn.send(l,d,z,center,-2,300);
        if(c==null)return;
        target=pick;reinforceAt=0;column=c.id;next=d.clock+72000;sd.setDirty();
        var n=new CampaignNode();n.temporary=true;n.id=TEMP;n.zone=z;n.type="PAC";
        for(int j=0;j<c.x.length;j+=64){
            var at=c.point(j);
            if(district(cd,z,at)!=pick)continue;
            for(int side:new int[]{-1,1}){
                double x=at.x+side*112,zp=at.z+side*92;
                if(district(cd,z,new Vec3(x,0,zp))!=pick || !CampaignRuntime.usable(l,d,n,x,zp))continue;
                n.pos=new Vec3(x,CampaignRuntime.surfaceY(l,x,zp),zp);
                d.nodes.put(TEMP,n);CampaignRuntime.createComponents(l,d,n);d.setDirty();break;
            }
            if(d.nodes.containsKey(TEMP))break;
        }
        if(!d.nodes.containsKey(TEMP)){
            ReliefColumn.retire(c);
            target=-1;column=null;next=d.clock+1200;
            sd.setDirty();CampaignConvoyData.get(l).setDirty();return;
        }
        l.getServer().getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                "§c[反攻] 敌车队逼近城 "+pick+"  X "+cd.x[pick]+"  Z "+cd.z[pick]+"，请拦截"),false);
    }
    void cancel(CampaignSiegeData sd,long clock){
        next=clock+12000;reinforceAt=0;target=remaining=-1;column=null;sd.setDirty();
    }
    void end(CampaignSiegeData sd,boolean won,long clock){
        // Only called after an actual defence. An intercepted convoy or a timed-out raid never counts.
        if(!won && defending(target))sd.fronts.logistics.defeated(target,clock);
        clear(sd,won,clock);
    }
    private void clear(CampaignSiegeData sd,boolean won,long clock){
        if(target>=0)losses[target]=0;
        if(won)ceasefire=System.currentTimeMillis()+32L*3600000;
        next=clock+12000;reinforceAt=0;target=remaining=-1;column=null;sd.setDirty();
    }
}
