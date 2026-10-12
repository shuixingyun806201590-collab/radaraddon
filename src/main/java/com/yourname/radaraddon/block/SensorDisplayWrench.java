package com.yourname.radaraddon.block;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Create 扳手检测。独立顶层类，避免 EventBus / Block 内部类 CNF。
 * 不用 AllItems.WRENCH（compile 缺 registrate ItemEntry）。
 */
public final class SensorDisplayWrench {

    private SensorDisplayWrench() {}

    public static boolean held(@Nullable Player player) {
        return player != null && isWrench(player.getMainHandItem());
    }

    public static boolean isWrench(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && "create:wrench".equals(id.toString());
    }
}
