package com.yourname.radaraddon.bread.cannon;

import net.minecraft.world.item.Item;

/** 机械臂模拟塞弹被拒的记忆（某炮座、某物品、到期 tick）。顶层记录，供 {@link MountReload} 用。 */
record MountInsertMiss(Item item, long until) {}
