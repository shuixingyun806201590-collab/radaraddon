package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.tank.TankSeatEntity;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.settings.IKeyConflictContext;

public enum TankKeyContext implements IKeyConflictContext {
    TANK_SEAT;

    @Override public boolean isActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen == null && mc.player != null
                && (mc.player.getVehicle() instanceof TankSeatEntity || TankSeatClient.active());
    }

    @Override public boolean conflicts(IKeyConflictContext other) { return other == this; }
}
