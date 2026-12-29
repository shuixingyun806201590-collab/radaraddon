package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretSearchContraption;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.simibubi.create.content.contraptions.AssemblyException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import java.util.HashSet;
import java.util.Set;

/** Read-only seat discovery. Same ship, or seats belonging to this ground turret's glued structure; never proximity. */
public final class CrewTurretOccupancy {
    private final Set<BlockPos> seats = new HashSet<>();
    private long scannedAt = Long.MIN_VALUE / 2, shipId = Long.MIN_VALUE;
    private boolean active, known;

    public boolean known() { return known; }
    public boolean hasSeats() { return !seats.isEmpty(); }

    public boolean occupied(ServerLevel level, TurretRingBlockEntity ring) {
        Object ship = VsPhysics.shipAt(level, ring.getBlockPos());
        long id = ship == null ? Long.MIN_VALUE : VsPhysics.shipId(ship);
        long now = level.getGameTime();
        if (now - scannedAt >= 20 || active != ring.active() || shipId != id) {
            scannedAt = now;
            active = ring.active();
            shipId = id;
            discover(level, ring, ship);
        }
        // A unified station keeps an existing crew-managed ring awake without changing a manual ring's policy.
        if ((ring.crewAutomatic() || hasSeats()) && com.yourname.radaraddon.tank.TankSeatSessions.driving(id)) return true;
        // The registry remains reliable when VS leaves the seat entity's spatial section behind.
        for (CrewSeatEntity seat : CrewSeatTicker.snapshot()) {
            if (seat.isRemoved() || seat.level() != level || seat.seatPos() == null) continue;
            boolean aboard = seats.contains(seat.seatPos());
            if (!aboard && ship != null) {
                Object owner = VsPhysics.shipAt(level, seat.seatPos());
                aboard = owner != null && VsPhysics.shipId(owner) == id;
            }
            if (!aboard) continue;
            for (var rider : seat.getPassengers()) {
                if (rider.isAlive() && (rider instanceof Player p ? !p.isSpectator() : CrewKinds.isCrew(rider))) {
                    seats.add(seat.seatPos().immutable());
                    return true;
                }
            }
        }
        return false;
    }

    private void discover(ServerLevel level, TurretRingBlockEntity ring, Object ship) {
        seats.clear();
        known = true;
        if (ship != null) {
            if (VsPhysics.localBounds(ship) == null) { known = false; return; }
            CrewShipScan.forEach(level, ship, be -> {
                if (be instanceof CrewSeatBlockEntity) seats.add(be.getBlockPos().immutable());
            });
            return;
        }
        java.util.List<BlockPos> cells;
        if (ring.active()) cells = ring.liveCells();
        else {
            TurretSearchContraption search = new TurretSearchContraption(ring.getBlockPos());
            try {
                if (!search.search(level)) { known = false; return; }
                cells = search.worldPositions();
            } catch (AssemblyException e) {
                // Create's expected assembly failures (including unloaded chunks) are not an empty-crew observation.
                known = false;
                return;
            }
        }
        for (BlockPos p : cells) {
            if (!level.isLoaded(p)) { known = false; continue; }
            if (ExistingBlockEntities.get(level, p) instanceof CrewSeatBlockEntity) seats.add(p.immutable());
        }
    }
}
