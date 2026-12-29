package com.yourname.radaraddon.magazine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 允许进入弹药库的物品。整栈复制，禁止剥 NBT。
 */
public final class MagazineAmmoFilter {

    private MagazineAmmoFilter() {}

    public static boolean isAllowed(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (com.yourname.radaraddon.tank.TankAmmoKind.of(stack) != null) return true;
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                && blockItem.getBlock() instanceof rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonMunitionBlock) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return false;
        String ns = id.getNamespace();
        String path = id.getPath();
        boolean cbc = "createbigcannons".equals(ns) || "cbcmoreshells".equals(ns) || ns.startsWith("cbc");
        if (!cbc) return false;
        return path.contains("shell") || path.contains("shot") || path.contains("cartridge")
                || path.contains("round") || path.contains("powder") || path.contains("charge")
                || path.contains("autocannon") || path.contains("machine_gun");
    }

    /** 同种弹药：同物品 + 同 NBT（引信 / Power 不同视为不同种） */
    public static boolean sameAmmo(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.getItem() != b.getItem()) return false;
        CompoundTag ta = a.getTag();
        CompoundTag tb = b.getTag();
        if (ta == null && tb == null) return true;
        if (ta == null || tb == null) return false;
        return ta.equals(tb);
    }
}
