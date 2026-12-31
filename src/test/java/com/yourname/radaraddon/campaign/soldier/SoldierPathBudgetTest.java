package com.yourname.radaraddon.campaign.soldier;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

public class SoldierPathBudgetTest {
    @Before @After public void reset(){SoldierPathBudget.clear();}

    @Test public void aCrowdedNearPassCannotStarveRemoteRequests(){
        for(int i=0;i<16;i++)assertTrue(SoldierPathBudget.take(1));
        assertTrue(SoldierPathBudget.ray(1,176));
        assertFalse(SoldierPathBudget.ray(1,80,120));
        for(int i=0;i<8;i++)assertFalse(SoldierPathBudget.request(1,i,100+i,false,120));
        for(int i=0;i<8;i++)assertTrue(SoldierPathBudget.take(2));
        assertFalse(SoldierPathBudget.take(2));
        for(int i=0;i<8;i++)assertTrue(SoldierPathBudget.request(2,i,100+i,false,120));
        assertFalse(SoldierPathBudget.request(2,0,200,false,120));
        assertEquals(16,SoldierPathBudget.paths(2));
        assertTrue(SoldierPathBudget.ray(2,96));
        assertFalse(SoldierPathBudget.ray(2,1));
        assertTrue(SoldierPathBudget.ray(2,80,120));
        assertFalse(SoldierPathBudget.ray(2,1,120));
        assertEquals(176,SoldierPathBudget.rays(2));
        assertEquals(55,SoldierPathBudget.repath(110));
    }
}
