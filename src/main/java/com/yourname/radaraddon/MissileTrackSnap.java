package com.yourname.radaraddon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * 制导弹在途快照。必须顶层类：挂在 {@code MissileGuidanceSystem}（EventBus tick）
 * 上的内部类会在 Forge {@code ModuleClassLoader} 下 {@code NoClassDefFoundError}。
 */
public record MissileTrackSnap(
        ResourceKey<Level> dimension,
        long shipId,
        String className,
        int fadongji,
        int lostTicks
) {}
