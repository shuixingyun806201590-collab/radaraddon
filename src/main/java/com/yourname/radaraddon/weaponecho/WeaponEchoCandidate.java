package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.lang.ref.WeakReference;
import java.util.UUID;

/** One weak entry per join. Only transformed shipyard positions need recalculation. */
final class WeaponEchoCandidate extends WeakReference<Entity> {
    final UUID id;
    private int chunkX, chunkZ;
    private boolean located, shipyard;
    private long positionTick = Long.MIN_VALUE;
    private Vec3 position;
    long sampleTick = Long.MIN_VALUE;
    WeaponEchoRow row;

    WeaponEchoCandidate(Entity entity) {
        super(entity);
        id = entity.getUUID();
    }

    Vec3 worldPosition(Entity entity, long tick) {
        if (positionTick != tick) {
            int x = entity.getBlockX() >> 4, z = entity.getBlockZ() >> 4;
            if (!located || x != chunkX || z != chunkZ) {
                shipyard = VS2ReflectionHelper.isOfficialShipyardChunk(entity.level(), x, z);
                located = true;
                chunkX = x;
                chunkZ = z;
            }
            position = shipyard ? MunitionKinematics.worldPos(entity) : entity.position();
            positionTick = tick;
        }
        return position;
    }
}
