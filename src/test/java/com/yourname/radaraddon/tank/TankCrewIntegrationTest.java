package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretLeaseRules;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class TankCrewIntegrationTest {
    @Test public void commandSeatRespectsOccupancyAndReservation() {
        assertTrue(CrewRules.crewSeatBlock("radaraddon:tank_command_seat"));
        assertFalse(CrewRules.crewSeatBlock("radaraddon:troop_seat"));
        var near = new CrewAssignCrew(new UUID(1, 1), new double[]{1, 0, 0});
        var far = new CrewAssignCrew(new UUID(2, 2), new double[]{5, 0, 0});
        var crew = List.of(near, far);
        var seat = new CrewAssignSeat(CrewSeatAssign.ROLE_COMMANDER, 0, 0, 0, new double[3], false, far.id(), 20);
        assertEquals(List.of(new CrewAssignPick(0, far.id())), CrewSeatAssign.assign(List.of(seat), crew, 19));
        assertEquals(List.of(new CrewAssignPick(0, near.id())), CrewSeatAssign.assign(List.of(seat), crew, 20));
        var occupied = new CrewAssignSeat(CrewSeatAssign.ROLE_COMMANDER, 0, 0, 0, new double[3], true, far.id(), 20);
        assertTrue(CrewSeatAssign.assign(List.of(occupied), crew, 19).isEmpty());
    }

    @Test public void playerHasPriorityOverAiAndCanGiveControlBack() {
        var lease = new TurretLease();
        assertTrue(TurretLeaseRules.write(lease, TurretLease.AI, 10, true, false));
        assertTrue(TurretLeaseRules.write(lease, TurretLease.HAND, 10, true, false));
        assertFalse(TurretLeaseRules.write(lease, TurretLease.AI, 11, true, false));
        assertFalse(TurretLeaseRules.mayStop(lease, TurretLease.AI, 11));
        lease.release(TurretLease.HAND);
        assertTrue(TurretLeaseRules.write(lease, TurretLease.AI, 12, true, false));
    }

    @Test public void wallsAndInterveningShipsStopCrewFire() {
        assertFalse(TankCrewAi.clearLine(null, 7));
        assertTrue(TankCrewAi.clearLine(new WorldShipRayHit(Vec3.ZERO, WorldShipRayKind.MISS, 0, null), 0));
        var wall = new WorldShipRayHit(Vec3.ZERO, WorldShipRayKind.BLOCK, 0, null);
        assertFalse(TankCrewAi.clearLine(wall, 0));
        assertFalse(TankCrewAi.clearLine(wall, 7));
        var hull = new WorldShipRayHit(Vec3.ZERO, WorldShipRayKind.SHIP, 7, null);
        assertTrue(TankCrewAi.clearLine(hull, 7));
        assertFalse(TankCrewAi.clearLine(hull, 8));
        assertFalse(TankCrewAi.clearLine(hull, 0));
    }
}
