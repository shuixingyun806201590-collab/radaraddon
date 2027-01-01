package com.yourname.radaraddon.munitions;

import org.junit.Test;

import static org.junit.Assert.*;

public class AirDefenseHitTest {
    @Test public void groundCapsOnlyReduceCloseAndFarRounds() {
        assertEquals(6, AirDefenseHit.groundPower(AirDefenseTier.ofClassName("Closemissile1tansheEntity"), 16), 0);
        assertEquals(8, AirDefenseHit.groundPower(AirDefenseTier.ofClassName("Farmissile2tansheEntity"), 18), 0);
        assertEquals(2.5, AirDefenseHit.groundPower(AirDefenseTier.SRAAM, 2.5f), 0);
        assertEquals(6, AirDefenseHit.groundPower(AirDefenseTier.MRAAM, 6), 0);
        assertEquals(18, AirDefenseHit.groundPower(AirDefenseTier.ofClassName("ArmmissiletansheEntity"), 18), 0);
        assertEquals(16, AirDefenseHit.groundPower(AirDefenseTier.MANPADS, 16), 0);
        assertEquals(10, AirDefenseHit.groundPower(AirDefenseTier.HEAVY_SAM, 10), 0);
    }

    @Test public void aircraftRetainMountedPowerAndSurfaceShipsKeepLowerCaps() {
        boolean aircraft = AirDefenseTier.hullLike(true, false);
        boolean airborne = AirDefenseTier.hullLike(null, true);
        boolean hull = AirDefenseTier.hullLike(false, false);
        assertEquals(14, AirDefenseTier.SRAAM.blockPower(14, aircraft), 0);
        assertEquals(16, AirDefenseTier.SRAAM.blockPower(16, airborne), 0);
        assertEquals(18, AirDefenseTier.MRAAM.blockPower(18, aircraft), 0);
        assertEquals(5, AirDefenseTier.SRAAM.blockPower(16, hull), 0);
        assertEquals(7, AirDefenseTier.MRAAM.blockPower(18, hull), 0);
    }
}
