package com.yourname.radaraddon.arena;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 赛前快照原版背包/盔甲/副手/末影箱，赛中清空，赛后强制回滚（战场物品不带出）。
 * 精致背包等：若主背包里有非空容器物品，准备时拦截（P1 再深清）。
 */
public final class ArenaInventoryGuard {

    private ArenaInventoryGuard() {}

    public static CompoundTag snapshot(ServerPlayer player) {
        CompoundTag tag = new CompoundTag();
        ListTag inv = new ListTag();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            CompoundTag e = new CompoundTag();
            e.putInt("Slot", i);
            stack.save(e);
            inv.add(e);
        }
        tag.put("Inv", inv);

        ListTag ender = new ListTag();
        for (int i = 0; i < player.getEnderChestInventory().getContainerSize(); i++) {
            ItemStack stack = player.getEnderChestInventory().getItem(i);
            if (stack.isEmpty()) continue;
            CompoundTag e = new CompoundTag();
            e.putInt("Slot", i);
            stack.save(e);
            ender.add(e);
        }
        tag.put("Ender", ender);
        tag.putInt("Xp", player.totalExperience);
        tag.putInt("XpLevel", player.experienceLevel);
        tag.putFloat("XpProgress", player.experienceProgress);
        return tag;
    }

    public static void clearAll(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getEnderChestInventory().clearContent();
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
    }

    public static void restore(ServerPlayer player, CompoundTag tag) {
        clearAll(player);
        if (tag == null) return;
        Inventory inventory = player.getInventory();
        ListTag inv = tag.getList("Inv", Tag.TAG_COMPOUND);
        for (int i = 0; i < inv.size(); i++) {
            CompoundTag e = inv.getCompound(i);
            int slot = e.getInt("Slot");
            ItemStack stack = ItemStack.of(e);
            if (slot >= 0 && slot < inventory.getContainerSize()) {
                inventory.setItem(slot, stack);
            }
        }
        ListTag ender = tag.getList("Ender", Tag.TAG_COMPOUND);
        for (int i = 0; i < ender.size(); i++) {
            CompoundTag e = ender.getCompound(i);
            int slot = e.getInt("Slot");
            ItemStack stack = ItemStack.of(e);
            if (slot >= 0 && slot < player.getEnderChestInventory().getContainerSize()) {
                player.getEnderChestInventory().setItem(slot, stack);
            }
        }
        if (tag.contains("XpLevel")) {
            player.setExperienceLevels(tag.getInt("XpLevel"));
            player.setExperiencePoints(Math.max(0, tag.getInt("Xp")));
            player.experienceProgress = tag.getFloat("XpProgress");
        }
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
    }

    /** 粗检：带 BlockEntityTag/Items 的非空容器物品则禁止准备 */
    public static String validateEmptyable(ServerPlayer player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            CompoundTag tag = st.getTag();
            if (tag == null) continue;
            if (tag.contains("Items") || tag.contains("Inventory")
                    || tag.contains("BlockEntityTag")
                    || tag.contains("InventoryContents")) {
                return "§c请先清空/卸下容器类物品（含精致背包等），或使用空身测试";
            }
        }
        return null;
    }
}
