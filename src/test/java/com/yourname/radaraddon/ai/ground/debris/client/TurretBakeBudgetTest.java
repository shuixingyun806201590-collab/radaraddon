package com.yourname.radaraddon.ai.ground.debris.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class TurretBakeBudgetTest {
    @Test public void multiplePassesAndWrecksShareAllowance() {
        var budget=new TurretBakeBudget();
        assertEquals(1_250_050,budget.deadline(1,50));
        budget.charge(1_000_000);
        assertEquals(250_100,budget.deadline(1,100));
        budget.charge(300_000);
        assertEquals(500,budget.deadline(1,500));
        assertEquals(1_250_500,budget.deadline(2,500));
    }

    @Test public void cheapWorkIsBoundedEvenWithCoarseClock() {
        var budget=new TurretBakeBudget();
        for(int i=0;i<64;i++) {
            assertTrue(budget.deadline(1,5)>5);
            budget.charge(0);
        }
        assertEquals(5,budget.deadline(1,5));
    }
}
