package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTankBoard;
import com.yourname.radaraddon.campaign.siege.SiegeTankOrder;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeVehicleTest {
    @Test public void noSecondDefenderForAnyReadinessMask(){
        for(var pair:CityDefense.values()){
            assertEquals(1,pair.vehicleCap());
            for(int flags=0;flags<16;flags++){
                for(int live=1;live<=3;live++)
                    assertNull(pair.nextVehicle((flags&1)!=0,(flags&2)!=0,(flags&4)!=0,(flags&8)!=0,live));
            }
            assertNotNull(pair.nextVehicle(true,true,true,true,0));
        }
    }

    @Test public void duplicateOrdersAndMultiUnitOrdersShareOneSeatPerTown(){
        var board=new SiegeTankBoard();
        var sectors=SiegeSectors.cut(List.of(new SiegeZone(0,"A",0,0,64)),Set.of(0L));
        var spawner=new CampaignSiegeSpawner();
        spawner.d=new CampaignSavedData();
        spawner.d.nodes.put(0,new CampaignNode());
        spawner.defense=CityDefense.MOBILE;
        for(int slot=1;slot<=2;slot++){
            board.town(slot,sectors,null,0,0,150,0);
            spawner.activeTown=slot;
            spawner.live=board.liveTanks(slot);
            spawner.tankReady=spawner.ifvReady=true;
            board.order(new SiegeTankOrder(slot,3,0,0));
            board.order(new SiegeTankOrder(slot,1,0,0));
            assertEquals(1,SiegeTankPlan.consume(board,new int[SiegeTankBoard.ZONES][],
                    new double[0],new double[0],0,spawner));
            assertEquals(1,board.liveTanks(slot));
            assertEquals(slot,spawner.d.units.size());
            assertTrue(spawner.ifvReady);
            assertTrue(board.pending().isEmpty());
        }
    }

    @Test public void onlyAutomaticCityInfantryUsesVirtualTransport(){
        var f=new LiftFlight(1,UUID.randomUUID(),0,-1);
        var c=new LiftCargo("P2",Vec3.ZERO);
        f.cargo.add(c);
        assertFalse(f.cityDrop());
        c.people=6;
        assertFalse(f.cityDrop());
        c.town=2;
        assertTrue(f.cityDrop());
        var other=new LiftFlight(2,UUID.randomUUID(),0,4);
        other.cargo.add(c);
        assertFalse(other.cityDrop());
    }
}
