package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.tac.HeliPlanner;
import com.yourname.radaraddon.ai.tac.HeliRoster;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class FrontHelicoptersTest {
    @Test public void everySubsetDrawsOnlyLoadedBlueprintsWithGroundBias(){
        var keys=new ArrayList<>(AirCorps.HELIS);
        keys.add(AirCorps.AA);
        var kinds=new HashSet<Integer>();
        for(int mask=0;mask<(1<<keys.size());mask++){
            var ready=new HashSet<String>();
            for(int i=0;i<keys.size();i++)if((mask&(1<<i))!=0)ready.add(keys.get(i));
            if(ready.isEmpty()){
                assertNull(FrontHelicopters.choose(ready::contains,n->{throw new AssertionError("no pool");}));
                continue;
            }
            int size=ready.size()*2-(ready.contains(AirCorps.AA)?1:0);
            var picks=new ArrayList<String>();
            for(int i=0;i<size;i++){
                int ticket=i;
                String key=FrontHelicopters.choose(ready::contains,n->{assertEquals(size,n);return ticket;});
                assertTrue(ready.contains(key));
                picks.add(key);
                kinds.add(HeliRoster.kind(key.substring(key.indexOf(':')+1)));
            }
            for(String key:ready)assertEquals(key.equals(AirCorps.AA)?1:2,java.util.Collections.frequency(picks,key));
        }
        assertEquals(Set.of(HeliPlanner.KIND_GUN,HeliPlanner.KIND_AGM,HeliPlanner.KIND_RK,HeliPlanner.KIND_AA),kinds);
    }

    @Test public void groundVehiclesNeedNoFirstShotAndHighAircraftStillNeedProvocation(){
        for(double height:new double[]{0,4,9.99}){
            var observer=new FrontObservation();
            observer.sample(100,new CampaignConfig(),0,400,height,true,false,false);
            assertTrue(observer.heli);
            assertTrue(FrontHelicopters.alert(false,47,height,600,false));
            assertFalse(FrontHelicopters.alert(false,47,height,601,false));
        }
        assertTrue(FrontHelicopters.alert(true,47,9,400,false));
        assertTrue(FrontHelicopters.alert(true,47,180,600,false));
        assertFalse(FrontHelicopters.alert(true,47,181,600,false));
        assertFalse(FrontHelicopters.alert(true,0,30,100,true));
        assertTrue(FrontHelicopters.alert(true,47,200,800,true));
        assertFalse(FrontHelicopters.alert(true,47,200,801,true));
    }

    @Test public void patrolSurvivesReloadAndReleasesOnReturnOrLoss(){
        var u=new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|1,1,0,CampaignKind.HELI,Vec3.ZERO);
        u.group=FrontHelicopters.GROUP;
        u.reinforcement=true;
        u.task="REINFORCE";
        u.blueprint=AirCorps.AA;
        u.ammo=0;
        u.loadoutKnown=true;
        var saved=CampaignUnit.load(u.save());
        assertEquals(u.blueprint,saved.blueprint);
        assertTrue(FrontHelicopters.managed(saved) && FrontHelicopters.available(saved) && saved.armed());
        saved.supportTown=1;
        assertFalse(FrontHelicopters.managed(saved));
        saved.supportTown=-1;
        saved.task="RETURN";
        assertFalse(FrontHelicopters.available(saved));
        saved.task="ENGAGE";
        saved.shell=true;
        assertFalse(FrontHelicopters.available(saved));
        saved.shell=false;
        saved.lastHit=1234;
        assertFalse(FrontHelicopters.cooling(saved,1235));
        saved.destroyed=true;
        var loss=CampaignUnit.load(saved.save());
        assertFalse(FrontHelicopters.available(loss));
        assertTrue(FrontHelicopters.cooling(loss,1234+899));
        assertFalse(FrontHelicopters.cooling(loss,1234+900));
    }
}
