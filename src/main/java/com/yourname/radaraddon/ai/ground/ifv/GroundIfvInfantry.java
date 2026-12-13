package com.yourname.radaraddon.ai.ground.ifv;

import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** Built-in infantry feed from Minecraft's loaded entity spatial index, not the external ownership-provider buffer.
 * Native friendly infantry normally has a 32-unit server cap; leave room for campaign soldiers in the same corridor.
 * The extra result distinguishes a complete safety query from a genuinely overcrowded corridor without loading chunks.
 */
final class GroundIfvInfantry {
    static final int MAX_CHECKS = 128;
    static final int SENSE_BUCKETS = 8;

    private GroundIfvInfantry() {}

    /** bucket=-1 is the unfiltered safety feed. Sensing rotates buckets so a dense first batch cannot starve the rest. */
    static List<SoldierMob> nearby(ServerLevel level, AABB bounds, int bucket) {
        List<SoldierMob> out = new ArrayList<>();
        if (!VsPhysics.isLiveLevel(level) || bounds == null) return out;
        level.getEntities(EntityTypeTest.forClass(SoldierMob.class), bounds,
                soldier -> soldier.isAlive() && !soldier.isRemoved() && soldier.level() == level
                        && (bucket < 0 || Math.floorMod(soldier.getUUID().hashCode(), SENSE_BUCKETS) == bucket),
                out, MAX_CHECKS + (bucket < 0 ? 1 : 0));
        return out;
    }
}
