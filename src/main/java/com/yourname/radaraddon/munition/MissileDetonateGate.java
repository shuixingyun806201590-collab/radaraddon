package com.yourname.radaraddon.munition;

import net.minecraft.world.entity.Entity;

/**
 * 空空/近炸可能被 trail、onHit、MGS 同时点着。只允许炸一次。
 * 必须顶层类。
 */
public final class MissileDetonateGate {

    public static final String NBT = "radar_blew";

    private MissileDetonateGate() {}

    public static boolean claim(Entity e) {
        if (e == null) {
            return false;
        }
        if (e.getPersistentData().getBoolean(NBT)) {
            return false;
        }
        e.getPersistentData().putBoolean(NBT, true);
        return true;
    }
}
