package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontPlan;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.Test;
import static org.junit.Assert.*;

public class CityFrontZoneTest {
    private static CampaignSavedData map(){
        var map=new CampaignSavedData();
        var region=new CampaignRegion();
        region.x=new double[]{-9000,9000,9000,-9000};
        region.z=new double[]{-9000,-9000,9000,9000};
        map.regions.add(region);
        return map;
    }
    private static CampaignCityData towns(){
        var cd=new CampaignCityData();
        for(int i:new int[]{0,4}){
            cd.state[i]=CampaignCityData.BUILT;
            cd.radius[i]=240;
            cd.x[i]=i==0?-1531:1543;
            cd.z[i]=-111;
        }
        return cd;
    }
    @Test public void noCaptureProducesDormantSitesAndSurvivesSave(){
        var sd=new CampaignSiegeData();
        var cd=towns();var map=map();
        sd.fronts.refresh(null,cd,map,sd);
        var root=new CompoundTag();
        sd.fronts.save(root);
        var zones=root.getCompound("fronts").getList("cityZones",Tag.TAG_COMPOUND);
        assertEquals(8,zones.size());
        for(int i=0;i<zones.size();i++)assertFalse(zones.getCompound(i).getBoolean("active"));
        var next=new CampaignSiegeData();
        next.fronts.load(root);
        next.taken.add(0);
        next.fronts.refresh(null,cd,map,next);
        var saved=new CompoundTag();next.fronts.save(saved);
        var after=saved.getCompound("fronts").getList("cityZones",Tag.TAG_COMPOUND);
        int total=0;
        for(int i=0;i<zones.size();i++){
            var a=CityFrontZone.load(zones.getCompound(i));
            var b=CityFrontZone.load(after.getCompound(i));
            assertEquals(a.edge().seed(),b.edge().seed());
            if(!b.active())continue;
            assertEquals(0,b.edge().held());assertEquals(4,b.edge().other());total++;
        }
        assertEquals(2,total);
    }
    @Test public void eachNormalAndDrillStripHasContinuousPrimaryWalk(){
        var unique=new HashSet<Long>();
        for(int direction=0;direction<4;direction++){
            var zone=new CityFrontZone(0,direction,1001,-160,-308,1,-1,false);
            var e=zone.edge();
            assertEquals(zone,CityFrontZone.load(zone.save()));
            for(int side:new int[]{-1,1})for(int index=-5;index< -1;index++){
                var strip=new FrontStrip(e,index,side,1);
                assertTrue(unique.add(strip.id));
                lane(strip);
            }
        }
        lane(new FrontStrip(TrenchField.edge(0,0,true,1,777),-1,1,1));
    }
    private static void lane(FrontStrip strip){
        long mask=0;var rows=new HashSet<Integer>();var e=strip.edge;
        for(var p=strip.next(mask);p!=null;p=strip.next(mask)){
            assertTrue(p.part()<8);mask|=1L<<p.part();
            for(var b:p.blocks()){
                int k=e.major(b.x(),b.z());
                if(b.dy()==-2 && e.minor(b.x(),b.z())==FrontPlan.center(e,k,strip.side,0))rows.add(k);
            }
        }
        assertEquals(32,rows.size());
    }
    @Test public void mountainStepsNeverFlattenOrExceedOneBlock(){
        int previous=Integer.MIN_VALUE;
        for(int y:new int[]{70,72,73,73,74,76,76,77,76,74,73,72,71,69,69,69}){
            int current=FrontSurvey.stepHeight(y,previous);
            if(previous!=Integer.MIN_VALUE)assertTrue(Math.abs(current-previous)<=1);
            assertTrue(Math.abs(y-current)<=2);
            previous=current;
        }
        assertEquals(69,previous);
    }
    @Test public void bothSidesReactToTheSameAdvancingCells(){
        assertFalse(CityFrontZone.reached(false,2));assertTrue(CityFrontZone.reached(false,1));
        assertFalse(CityFrontZone.reached(true,1));assertTrue(CityFrontZone.reached(true,2));
        assertTrue(CityFrontZone.reached(true,3));assertTrue(CityFrontZone.reached(false,3));
    }
    @Test public void registrationPrecedesOccupation(){
        var towns=towns();towns.state[4]=CampaignCityData.SITED;
        var sd=new CampaignSiegeData();sd.taken.add(0);
        sd.fronts.refresh(null,towns,map(),sd);
        var root=new CompoundTag();sd.fronts.save(root);
        var zones=root.getCompound("fronts").getList("cityZones",Tag.TAG_COMPOUND);
        assertEquals(8,zones.size());
        for(int i=0;i<zones.size();i++)assertFalse(zones.getCompound(i).getBoolean("active"));
    }
    @Test public void corruptedOrUnalignedRegistrationIsIgnored(){
        var t=new CityFrontZone(0,1,777,-160,-300,1,-1,false).save();
        t.putInt("from",-161);assertNull(CityFrontZone.load(t));
        t.putInt("from",-160);t.putInt("town",Integer.MIN_VALUE);assertNull(CityFrontZone.load(t));
        assertNull(CityFrontZone.load(new CompoundTag()));
    }
}
