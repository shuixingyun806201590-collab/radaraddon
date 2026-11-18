package com.yourname.radaraddon.vs2;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * TK-015 规则 1 的两端入口。
 * <ul>
 * <li>服务端 {@link #at}：船坞点 → 锚点（船上带 shipId + 船坞坐标 + 仿真变换世界点；不在船上只有世界点）。</li>
 * <li>客户端 {@link #renderTransform}/{@link #resolve}：该船<b>渲染</b>变换（VS ClientShip renderTransform，
 *     {@link VS2ReflectionHelper#resolveShipTransform} 优先取它，本帧 partialTick 已插值）→ 本帧世界位置；
 *     船不认识就用世界兜底点。</li>
 * </ul>
 * 只走 VsPhysics，FakeLevel 由 VsPhysics.isLiveLevel 挡掉。
 */
public final class ShipAnchor {
    private ShipAnchor() {}

    /** 服务端：storage（可能是船坞）坐标点 → 锚点；船无变换时返回 null。 */
    @Nullable
    public static ShipAnchorPoint at(Level level, Vec3 storagePoint) {
        if (storagePoint == null) return null;
        Object ship = VsPhysics.shipAt(level, BlockPos.containing(storagePoint));
        if (ship == null) return ShipAnchorPoint.world(storagePoint.x, storagePoint.y, storagePoint.z);
        Vec3 w = VsPhysics.pointToWorld(ship, storagePoint, false);
        if (w == null) return null;
        return new ShipAnchorPoint(VsPhysics.shipId(ship), storagePoint.x, storagePoint.y, storagePoint.z, w.x, w.y, w.z);
    }

    /** 客户端：该船本帧渲染变换；船不在本机返回 null（调用方用世界兜底）。 */
    @Nullable
    public static ShipPointTransform renderTransform(Level level, long shipId) {
        if (shipId == 0L || level == null) return null;
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship == null) return null;
        return (x, y, z) -> {
            Vec3 w = VsPhysics.pointToWorld(ship, new Vec3(x, y, z), true);
            return w == null ? null : new double[]{w.x, w.y, w.z};
        };
    }

    /**
     * 服务端：世界方向 → 命中点所在坐标系的方向（在船上就是船坞坐标系；不在船上原样返回；船无变换时 null）。
     * VFX-HIT-2 用它在船坞坐标里沿弹道找装甲背面。
     */
    @Nullable
    public static Vec3 directionToLocal(Level level, Vec3 storagePoint, Vec3 worldDir) {
        if (storagePoint == null || worldDir == null) return null;
        Object ship = VsPhysics.shipAt(level, BlockPos.containing(storagePoint));
        if (ship == null) return worldDir;
        return VsPhysics.directionToLocal(ship, worldDir, false);
    }

    /**
     * 服务端：已知船号的世界命中点 → 船坞点（审查 VFX-HIT-1 8.1 问题 1：地面炮塔、RCWS、士兵的命中点是世界点，
     * 不换回船坞点就带不上船锚）。shipId 为 0、船不在或换算失败时原样返回世界点。
     */
    public static Vec3 storagePoint(Level level, long shipId, Vec3 world) {
        if (shipId == 0L || world == null) return world;
        Object ship = VsPhysics.shipById(level, shipId);
        if (ship == null) return world;
        Vec3 yard = VsPhysics.pointToLocal(ship, world, false);
        return yard == null ? world : yard;
    }

    /** 客户端：锚点本帧世界位置。 */
    public static Vec3 resolve(Level level, ShipAnchorPoint p) {
        double[] r = p.resolve(p.onShip() ? renderTransform(level, p.shipId) : null);
        return new Vec3(r[0], r[1], r[2]);
    }
}
