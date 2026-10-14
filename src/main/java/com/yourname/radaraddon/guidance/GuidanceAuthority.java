package com.yourname.radaraddon.guidance;

import net.minecraft.world.entity.Entity;

/** 面包 trail / 其它飞控：我们拥有舵面时禁止改速度。 */
public final class GuidanceAuthority {

    private GuidanceAuthority() {}

    public static boolean ownsSteering(Entity missile) {
        return GuidanceContract.ownsSteering(missile);
    }

    /** trail 里：true = 跳过面包原制导，只留烟/推力包线 */
    public static boolean shouldSkipBreadHoming(Entity missile) {
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile)) return true;
        if (missile != null && missile.getPersistentData().getBoolean(LaserSpotGuidance.NBT_MANUAL)) {
            return true;
        }
        if (missile != null && missile.getPersistentData().getBoolean("radaraddon_gps_only")) {
            return false;
        }
        if (missile != null && missile.getPersistentData().getBoolean(LaserSpotGuidance.NBT_FROM_POD)) {
            return false;
        }
        return ownsSteering(missile);
    }
}
