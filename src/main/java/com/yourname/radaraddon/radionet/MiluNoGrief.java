package com.yourname.radaraddon.radionet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 米露"不破坏"只免米露自身弹药（PL-014 D2，用户 11-05）：弹体带 {@link #NBT_NOGRIEF} 标签的不掉块；
 * 没有来源的效果（无爆炸者的爆炸、燃烧/毒气铺面）只在创建那一刻、附近 {@link #NEAR_R} 格内有带标签的米露弹体时才免。
 * 不再有"区内一切武器都不掉块"的全局窗口。顶层类。
 */
public final class MiluNoGrief {

    public static final String NBT_NOGRIEF = "radaraddon_milu_nogrief";
    /** 无来源效果归属米露弹体的距离（与旧 onDetonate 兜底一致）。 */
    public static final double NEAR_R = 8.0;

    private MiluNoGrief() {}

    public static boolean tagged(@Nullable Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_NOGRIEF);
    }

    /** 无来源效果：此刻 {@link #NEAR_R} 格内有活着的、带标签的米露弹体。 */
    public static boolean taggedNear(@Nullable ServerLevel sl, @Nullable Vec3 at) {
        if (sl == null || at == null || !Double.isFinite(at.x) || !Double.isFinite(at.y) || !Double.isFinite(at.z)) return false;
        AABB box = new AABB(at, at).inflate(NEAR_R);
        return !sl.getEntitiesOfClass(Entity.class, box, e -> e != null && e.isAlive() && tagged(e)).isEmpty();
    }
}
