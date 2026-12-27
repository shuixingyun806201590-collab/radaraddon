package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** Non-player living contacts from Minecraft's loaded entity spatial index, not the external ownership-provider buffer.
 * The extra result distinguishes a complete safety query from a genuinely overcrowded corridor without loading chunks.
 */
final class GroundIfvInfantry {
    static final int MAX_CHECKS = 128;
    static final int SENSE_BUCKETS = 8;

    private GroundIfvInfantry() {}

    /** bucket=-1 is the unfiltered safety feed. Sensing rotates buckets so a dense first batch cannot starve the rest. */
    static List<LivingEntity> nearby(ServerLevel level, AABB bounds, int bucket) {
        List<LivingEntity> out = new ArrayList<>();
        if (!VsPhysics.isLiveLevel(level) || bounds == null) return out;
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class), bounds,
                entity -> entity.isAlive() && !entity.isRemoved() && entity.level() == level
                        && !(entity instanceof Player) && !entity.isPassenger()
                        && (bucket < 0 || Math.floorMod(entity.getUUID().hashCode(), SENSE_BUCKETS) == bucket),
                out, MAX_CHECKS + (bucket < 0 ? 1 : 0));
        return out;
    }
}
