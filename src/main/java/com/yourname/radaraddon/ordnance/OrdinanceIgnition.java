package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.MunitionState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Ignition request only. Does not publish a seeker and does not write velocity. */
public final class OrdinanceIgnition {
    private OrdinanceIgnition() {}

    public static void observe(ServerLevel level, Entity entity, MunitionState state, FlightCommand command) {
        if (state == null || command == null) return;
        boolean lit = state.elapsedSeconds >= OrdinanceBallisticFlight.IGNITE_TICKS / 20.0
                || engineAlreadyLit(entity);
        command.ignitionRequested = lit;
        command.throttle = lit ? 1.0 : 0.0;
        command.bodyForceX = command.bodyForceY = command.bodyForceZ = 0;
        command.bodyTorqueX = command.bodyTorqueY = command.bodyTorqueZ = 0;
    }

    private static boolean engineAlreadyLit(Entity entity) {
        if (entity == null) return false;
        CompoundTag data = entity.getPersistentData();
        return data.getBoolean(OrdinanceBallisticFlight.NBT_ENG)
                || (entity instanceof OrdinanceMissileEntity missile && missile.engineLit());
    }
}
