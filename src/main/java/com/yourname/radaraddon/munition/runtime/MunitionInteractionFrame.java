package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayTarget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/** One dimension/tick snapshot shared by all munitions; never used off the server thread. */
final class MunitionInteractionFrame {
    final List<Vec3> players = new ArrayList<>();
    final List<WorldShipRayTarget> ships = new ArrayList<>();
    void capture(ServerLevel level) {
        players.clear(); ships.clear();
        for (var player : level.players()) players.add(player.position());
        for (Object ship : VsPhysics.allShips(level)) {
            long id = VsPhysics.shipId(ship);
            if (id > 0) ships.add(new WorldShipRayTarget(ship, id, VS2ReflectionHelper.getShipAABB(ship)));
        }
    }
    boolean precise(AABB sweep, boolean wasPrecise) {
        AABB playerRegion = sweep.inflate(wasPrecise ? 128 : 96);
        for (Vec3 player : players) if (playerRegion.contains(player)) return true;
        AABB shipRegion = sweep.inflate(wasPrecise ? 64 : 48);
        for (WorldShipRayTarget ship : ships)
            if (ship.bounds() == null || shipRegion.intersects(ship.bounds())) return true;
        return false;
    }
    void candidates(AABB sweep, List<WorldShipRayTarget> out) {
        out.clear();
        for (WorldShipRayTarget ship : ships)
            if (ship.bounds() == null || sweep.inflate(.25).intersects(ship.bounds())) out.add(ship);
    }
}
