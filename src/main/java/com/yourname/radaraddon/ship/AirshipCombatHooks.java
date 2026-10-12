package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 战斗耦合：爆炸伤桨、射击后坐力进总线。
 */
public final class AirshipCombatHooks {

    private AirshipCombatHooks() {}

    public static void onExplosionAffect(Level level, BlockPos pos, float damage) {
        if (level == null || pos == null || level.isClientSide) return;
        try {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof HeliRotorBlockEntity rotor) {
                rotor.damageIntegrity(damage);
            }
        } catch (Throwable ignored) {}
    }

    /** 舰上开炮：沿射击反方向短时力矩扰动 */
    public static void applyShotRecoil(ServerLevel level, BlockPos from, Vec3 shotDirWorld) {
        try {
            if (level == null || from == null || shotDirWorld == null) return;
            Object ship = VsPhysics.shipAt(level, from);
            if (ship == null) return;
            long shipId = VS2ReflectionHelper.getShipId(ship);
            if (shipId <= 0L || !AirshipForceBus.hasActiveRotors(shipId)) return;
            Vec3 dir = shotDirWorld.normalize();
            Vec3 torque = new Vec3(-dir.z, 0, dir.x).scale(25_000.0);
            AirshipForceBus.applyRecoil(shipId, ship, torque);
        } catch (Throwable ignored) {}
    }
}
