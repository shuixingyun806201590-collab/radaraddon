package com.yourname.radaraddon.combat;

import org.junit.Test;
import static org.junit.Assert.*;

public class MissileReceiptTest {
    @Test public void simultaneousDifferentWeaponsKeepTheirOwnHealthAndFullPublicCredit() {
        String world = "missile_receipt_test";
        try {
            for (ShipDamageKind kind : new ShipDamageKind[]{ShipDamageKind.MASS_FRACTION, ShipDamageKind.BLOCKS}) {
                ShipDamageLedger.note(world, 20, 3, 4, "", "", kind, 5, true);
                ShipDamageLedger.note(world, 20, 3, 4, "", "", kind, 2);
                ShipDamageLedger.note(world, 20, 3, 4, "", "", kind, 7, true);
                ShipDamageNote[] notes = ShipDamageLedger.drainDamage(world);
                assertEquals(1, notes.length);
                assertEquals(14, notes[0].amount, 0);
                assertEquals(2, notes[0].airframeAmount, 0);
                ShipDamageLedger.note(world, 21, 3, 4, "", "", kind, 3, true);
                assertEquals(0, ShipDamageLedger.drainDamage(world)[0].airframeAmount, 0);
            }
        } finally {
            ShipDamageLedger.clearWorld(world);
        }
    }
}
