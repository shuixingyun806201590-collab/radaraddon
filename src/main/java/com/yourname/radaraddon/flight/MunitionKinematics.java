package com.yourname.radaraddon.flight;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 被 VS 拖进船坞时，实体的位置和速度是船坞坐标。
 * 制导一律用世界坐标算，写回前再变回实体当前坐标系。
 */
public final class MunitionKinematics {

    private MunitionKinematics() {}

    public static Vec3 worldPos(Entity entity) {
        if (entity == null) return Vec3.ZERO;
        Object ship = shipOf(entity);
        if (ship == null) return entity.position();
        Vec3 world = VS2ReflectionHelper.shipyardPosToWorld(
                ship, entity.getX(), entity.getY(), entity.getZ());
        return world != null ? world : entity.position();
    }

    public static Vec3 worldDelta(Entity entity) {
        if (entity == null) return Vec3.ZERO;
        Vec3 vel = entity.getDeltaMovement();
        Object ship = shipOf(entity);
        if (ship == null) return vel;
        Vec3 world = VS2ReflectionHelper.transformDirectionToWorld(ship, vel);
        return world != null ? world : vel;
    }

    /** 实体坐标系里的方向（弹轴）换成世界方向。 */
    public static Vec3 toWorldDir(Entity entity, Vec3 entityDir) {
        if (entityDir == null) return Vec3.ZERO;
        Object ship = shipOf(entity);
        if (ship == null) return entityDir;
        Vec3 world = VS2ReflectionHelper.transformDirectionToWorld(ship, entityDir);
        return world != null ? world : entityDir;
    }

    /** 世界方向写回实体当前坐标系（船坞里就是船坞方向）。 */
    public static Vec3 toEntityDir(Entity entity, Vec3 worldDir) {
        if (worldDir == null) return Vec3.ZERO;
        Object ship = shipOf(entity);
        if (ship == null) return worldDir;
        Vec3 origin = VS2ReflectionHelper.worldPosToShipyard(ship, 0.0, 0.0, 0.0);
        Vec3 tip = VS2ReflectionHelper.worldPosToShipyard(ship, worldDir.x, worldDir.y, worldDir.z);
        if (origin == null || tip == null) return worldDir;
        return tip.subtract(origin);
    }

    private static Object shipOf(Entity entity) {
        Level level = entity.level();
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        int cx = Mth.floor(entity.getX()) >> 4;
        int cz = Mth.floor(entity.getZ()) >> 4;
        if (!VS2ReflectionHelper.isOfficialShipyardChunk(level, cx, cz)) return null;
        return VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(entity.position()));
    }
}
