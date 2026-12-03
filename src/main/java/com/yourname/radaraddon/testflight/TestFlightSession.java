package com.yourname.radaraddon.testflight;

import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

/** One explicitly enabled ride. Server-thread state only; never saved to a ship or player. */
final class TestFlightSession {
    final UUID playerId;
    final UUID seatId;
    final ResourceKey<Level> dimension;
    final long shipId;
    final Object ship;
    final long token;
    final Quaterniondc attitude;
    double speed;
    Vec3 holdPosition;

    TestFlightSession(UUID playerId, UUID seatId, ResourceKey<Level> dimension, long shipId,
                      Object ship, long token, Quaterniondc attitude, double speed) {
        this.playerId = playerId;
        this.seatId = seatId;
        this.dimension = dimension;
        this.shipId = shipId;
        this.ship = ship;
        this.token = token;
        this.attitude = new Quaterniond(attitude);
        this.speed = speed;
    }
}
