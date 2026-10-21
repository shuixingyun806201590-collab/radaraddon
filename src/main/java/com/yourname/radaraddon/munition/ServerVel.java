package com.yourname.radaraddon.munition;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 面包弹 trail procedure 在两端都跑；改速度只在服务端生效（用户 10-21：导弹/航弹抽搐）。
 * 服务端已把加速后的速度同步给客户端，客户端再乘一次助推就每 tick 预测超前、被下一个位置包拉回。
 */
public final class ServerVel {
    private ServerVel() {}
    public static void set(Entity e, Vec3 v) {
        if (e != null && v != null && !e.level().isClientSide()) e.setDeltaMovement(v);
    }
    public static void set(Entity e, double x, double y, double z) {
        if (e != null && !e.level().isClientSide()) e.setDeltaMovement(x, y, z);
    }
}
