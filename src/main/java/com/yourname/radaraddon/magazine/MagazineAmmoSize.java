package com.yourname.radaraddon.magazine;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** 炮弹越大，同样体积能装的发数越少。 */
public final class MagazineAmmoSize {

    private MagazineAmmoSize() {}

    /** 药包、药筒。{@code big_cartridge} 的 Power 是筒里的装药，不是发数。 */
    public static boolean isPowder(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem blockItem) {
            var block = blockItem.getBlock();
            if (block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock
                    || block instanceof rbasamoyai.createbigcannons.munitions.big_cannon.propellant.PowderChargeBlock) {
                return true;
            }
        }
        String path = path(stack);
        if (path.contains("big_cartridge")) return true;
        return path.contains("powder") || path.contains("propellant") || path.contains("charge");
    }

    public static int cartridgePower(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !isPowder(stack)) return 0;
        int power = stack.hasTag() ? stack.getTag().getInt("Power") : 0;
        return power > 0 ? power : 1;
    }

    public static boolean damp(ItemStack stack) {
        return stack != null && stack.hasTag() && stack.getTag().getBoolean("Damp");
    }

    public static boolean isAutocannon(ItemStack stack) {
        if (isPowder(stack)) return false;
        String path = path(stack);
        return path.contains("autocannon") || path.contains("machine_gun");
    }

    /** 1 机炮，2 小炮弹或药包，4 大炮弹。 */
    public static int of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 4;
        if (isAutocannon(stack)) return 1;
        if (isPowder(stack)) return 2;
        String path = path(stack);
        if (path.contains("small") || path.contains("mortar") || "cbcmoreshells".equals(ns(stack))) {
            return 2;
        }
        return 4;
    }

    public static int stackLimit(int volume, ItemStack stack) {
        int vol = Math.max(1, volume);
        int size = Math.max(1, of(stack));
        return Math.max(1, (vol * 64) / size);
    }

    public static int energy(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        return stack.getCount() * of(stack);
    }

    private static String path(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "" : id.getPath();
    }

    private static String ns(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "" : id.getNamespace();
    }
}
