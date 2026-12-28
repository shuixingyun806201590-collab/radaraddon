package com.yourname.radaraddon.guidance.optical;

import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 按导弹实体弱引用缓存解析导引头状态（实体死亡/卸载自动回收，零每 tick 堆分配）。
 */
public final class AnalyticalSeekerStateCache {

    private static final Map<Entity, AnalyticalSeekerState> CACHE = new WeakHashMap<>();

    private AnalyticalSeekerStateCache() {}

    public static synchronized AnalyticalSeekerState of(Entity missile) {
        return CACHE.computeIfAbsent(missile, k -> new AnalyticalSeekerState());
    }

    /** 按空空/防空导弹实体类名与 AamKind 映射代际档位（拉开一型 kind 13 与二型 kind 16 代差）。 */
    public static SeekerOpticalProfile profileForAamEntity(Entity missile, AamKind kind) {
        if (kind == AamKind.AA_IR_RADAR) {
            return SeekerOpticalProfile.GEN2_IR_16;
        }
        if (missile != null) {
            String cn = missile.getClass().getName().toLowerCase();
            if (cn.contains("closemissile2") || cn.contains("closemissile_2")) {
                return SeekerOpticalProfile.GEN2_IR_16;
            }
        }
        return SeekerOpticalProfile.GEN1_IR_4;
    }
}
