package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.CampaignCitySiege;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.RegionOrders;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeLayout;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTerrain;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One read-only snapshot per search. No player or terrain references survive the search. */
public final class SiegeRear {
    public static final int SAFE=48, MIN=32, BASE_TRIES=8, TRIES=24, SEPARATION=24;
    private final ServerLevel level;
    private final SiegeSectors sec;
    private final boolean ally;
    private final List<Vec3> players=new ArrayList<>(), foes=new ArrayList<>();
    private SiegeTerrain ground;

    private SiegeRear(ServerLevel l, SiegeSectors sectors, boolean friendly){
        level=l; sec=sectors; ally=friendly;
        for(var p:l.players())if(!p.isSpectator() && p.isAlive() && !(p instanceof net.minecraftforge.common.util.FakePlayer)){
            var pos=CampaignIntel.playerPos(p);
            if(pos!=null)players.add(pos);
        }
        if(!ally){
            for(var s:FriendGroup.all(l))if(s.isAlive())foes.add(s.position());
        }else{
            SiegeInfantry.present(l,s->{foes.add(s.position());return false;});
            for(var unit:CampaignSavedData.get(l).units.values())
                if(unit.kind==CampaignKind.ARMOR && unit.alive() && unit.pos!=null)foes.add(unit.pos);
        }
        int side=ally?SoldierSide.FRIENDLY:SoldierSide.ENEMY;
        for(var soldier:FrontPlatoon.field())if(soldier.level()==l && soldier.isAlive() &&
                SoldierSide.hostile(side,soldier.side()))foes.add(soldier.position());
        RegionOrders.remoteGroups(l).visibleRows(row->{
            if(row.hasUUID("owner")==ally)return;
            double x=row.getDouble("x"),z=row.getDouble("z");
            for(var tag:row.getList("people",10)){
                var member=(net.minecraft.nbt.CompoundTag)tag;
                foes.add(new Vec3(x+RemoteSquads.memberOffset(member,true),0,z+RemoteSquads.memberOffset(member,false)));
            }
        });
    }

    public static SiegeRear snapshot(ServerLevel l,SiegeSectors sec,boolean ally){
        return new SiegeRear(l,sec,ally);
    }

    public static boolean clear(SiegeSectors sec,int x,int z){
        if(sec==null)return false;
        for(var zone:sec.zones)if(Math.abs(x-zone.x)<=12 && Math.abs(z-zone.z)<=12)return false;
        return true;
    }

    static boolean away(List<Vec3> from,int x,int z,int distance){
        for(var pos:from){
            double dx=x+.5-pos.x,dz=z+.5-pos.z;
            if(dx*dx+dz*dz<distance*distance)return false;
        }
        return true;
    }

    public boolean playerSafe(int x,int z,int distance){
        return away(players,x,z,Math.max(ally?SAFE:MIN,distance));
    }

    public boolean safe(int x,int z,int distance){
        return clear(sec,x,z) && playerSafe(x,z,distance) && away(foes,x,z,ally?SAFE:SEPARATION);
    }

    /** Base first, then the road on the rear half of a controlled sector. */
    public Vec3 pad(int town,int target,int attempt){
        if(sec==null || sec.layout==null || sec.zones.isEmpty())return null;
        var base=ally?sec.layout.friendly:sec.layout.enemy;
        int x,z;
        if(attempt<BASE_TRIES){
            double angle=level.random.nextDouble()*Math.PI*2;
            double radius=Math.sqrt(level.random.nextDouble())*(SiegeLayout.BASE_RADIUS-7);
            x=base.x+(int)Math.round(radius*Math.cos(angle));
            z=base.z+(int)Math.round(radius*Math.sin(angle));
        }else{
            int i=Math.floorMod(target+attempt-BASE_TRIES,sec.zones.size());
            if(CampaignCitySiege.holder(town,i)!=(ally?SiegeCapture.OURS:SiegeCapture.FOE))return null;
            var point=sec.zones.get(i);
            var front=target>=0 && target<sec.zones.size() && target!=i?sec.zones.get(target)
                    :ally?sec.layout.enemy:sec.layout.friendly;
            double angle=Math.atan2(point.z-front.z,point.x-front.x)+(level.random.nextDouble()-.5)*1.6;
            int r=sec.radius[i]-5;
            x=point.x+(int)Math.round(r*Math.cos(angle));z=point.z+(int)Math.round(r*Math.sin(angle));
            if(sec.at(x,z)!=i || !CampaignCitySiege.onStreet(town,x,z))return null;
        }
        if(!safe(x,z,MIN) || CampaignCitySiege.houseAt(x,z)!=null)return null;
        if(ground==null)ground=CampaignCitySiege.rearGround(level,town);
        if(!sec.layout.connected(ground,x,z))return null;
        var at=new BlockPos(x,ground.height(x,z)+1,z);
        return level.getWorldBorder().isWithinBounds(at)?Vec3.atBottomCenterOf(at):null;
    }
}
