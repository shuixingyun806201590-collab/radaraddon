package com.yourname.radaraddon.cannon;

import net.minecraft.server.level.ServerPlayer;

/** The caller has already reserved this many rounds from the vehicle's remaining allowance. */
public final class EventCannonSupply {
    private EventCannonSupply() {}

    public static int load(ServerPlayer p, AircraftCannonBlockEntity gun, CannonSupplyItem supply, int limit) {
        int n = AircraftCannonRules.remaining(limit);
        if (n == 0 || gun.isRemoved() || gun.getLevel() != p.serverLevel()) return 0;
        int before = gun.rounds();
        gun.refill(p, CannonSupplyItem.partial(supply.type, n));
        return gun.rounds() - before;
    }
}
