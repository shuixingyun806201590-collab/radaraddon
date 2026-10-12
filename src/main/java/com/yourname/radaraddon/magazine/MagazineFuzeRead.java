package com.yourname.radaraddon.magazine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** 从炮弹物品上读引信名和数据。顶层类，不写进界面。 */
public final class MagazineFuzeRead {

    public final String name;
    public final String detail;

    private MagazineFuzeRead(String name, String detail) {
        this.name = name == null ? "" : name;
        this.detail = detail == null ? "" : detail;
    }

    public static MagazineFuzeRead of(ItemStack shell) {
        if (shell == null || shell.isEmpty() || !shell.hasTag()) return none();
        CompoundTag block = shell.getTag().getCompound("BlockEntityTag");
        if (!block.contains("Fuze")) return none();
        ItemStack fuze = ItemStack.of(block.getCompound("Fuze"));
        if (fuze.isEmpty()) return none();
        String detail = "";
        CompoundTag tag = fuze.getTag();
        if (tag != null && tag.contains("FuzeTimer")) {
            int ticks = tag.getInt("FuzeTimer");
            int tenths = (Math.abs(ticks) * 10) / 20;
            detail = "定时 " + (tenths / 10) + "." + (tenths % 10) + "秒";
        }
        if (tag != null && tag.contains("DetonationDistance")) {
            String prox = "近炸 " + tag.getInt("DetonationDistance") + "格";
            detail = detail.isEmpty() ? prox : detail + " " + prox;
        }
        if (detail.isEmpty() && path(fuze).contains("impact")) detail = "碰炸";
        String name = fuze.getHoverName().getString();
        return new MagazineFuzeRead(name, detail);
    }

    public static MagazineFuzeRead none() {
        return new MagazineFuzeRead("无引信", "");
    }

    private static String path(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id == null ? "" : id.getPath();
    }
}
