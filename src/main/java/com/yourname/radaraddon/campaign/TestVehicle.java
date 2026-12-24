package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Identity of one loaded test NPC. Never infer it from a reused ship number or a blueprint. */
record TestVehicle(ServerLevel level, long id, GroundCoreBlockEntity core, UUID token, ArmorApproach approach) {
    TestVehicle(ServerLevel level, long id, GroundCoreBlockEntity core, UUID token) {
        this(level, id, core, token, new ArmorApproach());
    }
    boolean live() {
        // The cached pool can still include a just-spawned vehicle for up to a second.
        if (core.isRemoved() || (TaovAiBridge.pooled(id) && TaovAiBridge.availableNow().contains(id))) return false;
        var data = core.getPersistentData();
        if (data.hasUUID("SupportOwner") || data.getBoolean(GroundGuardCasualties.DEAD)) return false;
        Object ship = VsPhysics.loadedShipById(level,id);
        if (ship == null) return false;
        var yard = VsPhysics.shipLevel(level,ship);
        return yard == core.getLevel() && ExistingBlockEntities.get(yard,core.getBlockPos()) == core
                && VsPhysics.shipId(VsPhysics.shipAt(yard,core.getBlockPos())) == id;
    }
}
