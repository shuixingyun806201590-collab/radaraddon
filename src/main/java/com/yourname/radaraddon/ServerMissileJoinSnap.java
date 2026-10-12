package com.yourname.radaraddon;

import net.minecraft.server.level.ServerLevel;

/**
 * Join 时登记的在途弹。必须顶层类：挂在 {@code ServerEvents}（EventBus tick）上的
 * 内部 record 会在 Forge {@code ModuleClassLoader} 下 {@code NoClassDefFoundError}。
 */
public record ServerMissileJoinSnap(ServerLevel level, long shipId, String className) {}
