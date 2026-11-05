package com.yourname.radaraddon.ecs2;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.bread.cannon.MountedRackContraption;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ART-INT-1: Sea Sparrow boxes assembled on a CBC cannon mount (MountedRackContraption) answer the console too. Same rule as
 * the armory scan: mount anchored on the console's ship, or within 72 blocks on land. Only entities already loaded.
 */
public final class EcsAmMounts {
    private static final double RANGE = 48.0;

    private EcsAmMounts() {}

    public static void collect(ServerLevel level, BlockPos console, List<EcsShooter> out, int max) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, console);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        Vec3 world = VsShipCache.getBlockWorldPos(level, console);
        Set<Integer> seen = new HashSet<>();
        int n = 0;
        for (AABB box : new AABB[]{new AABB(console).inflate(RANGE), new AABB(world, world).inflate(RANGE)}) {
            for (AbstractContraptionEntity ace : VS2ReflectionHelper.getEntitiesOfClassSafe(level, AbstractContraptionEntity.class, box, Entity::isAlive)) {
                if (!seen.add(ace.getId()) || !(ace.getContraption() instanceof MountedRackContraption c)) continue;
                BlockPos anchor = c.anchor;
                if (anchor == null) continue;
                if (shipId != 0) {
                    Object s2 = VS2ReflectionHelper.getShipManagingPos(level, anchor);
                    if (s2 == null || VS2ReflectionHelper.getShipId(s2) != shipId) continue;
                } else if (anchor.distSqr(console) > 72 * 72) {
                    continue;
                }
                for (var e : c.presentBlockEntities.entrySet()) {
                    if (n >= max) return;
                    if (e.getValue() instanceof FleetLauncherBlockEntity f && EcsAmFleetShooter.controllable(f)) {
                        out.add(new EcsAmFleetShooter(f, ace, e.getKey(), anchor.offset(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ())));
                        n++;
                    }
                }
            }
        }
    }
}
