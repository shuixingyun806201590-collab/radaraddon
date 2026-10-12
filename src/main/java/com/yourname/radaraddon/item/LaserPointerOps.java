package com.yourname.radaraddon.item;

import com.yourname.radaraddon.IffRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** 手持激光指示器 NBT：{@code 开启} / IFF / 优先级。 */
public final class LaserPointerOps {

    public static final String NBT_ON = "\u5f00\u542f";
    public static final String NBT_IFF = "radaraddon_iff";
    public static final String NBT_PRI = "radaraddon_laser_pri";
    public static final String NBT_LAUNCH_IFF = "radaraddon_launch_iff";
    public static final String NBT_WIRED = "radaraddon_lgb_wired";
    public static final String NBT_AIM_X = "radaraddon_lgb_aim_x";
    public static final String NBT_AIM_Y = "radaraddon_lgb_aim_y";
    public static final String NBT_AIM_Z = "radaraddon_lgb_aim_z";

    public static final double MAX_LASE_RANGE = 2048.0;
    /** 指示器 PPI 半径；末段加强机动门槛。 */
    public static final double FAR_GATE = 600.0;
    /** 远火进光斑或指示员这么远才跟点（IFF/本舰吊舱仍要匹配）。 */
    public static final double FAR_ACQUIRE = 600.0;
    public static final int MAX_WIRES = 16;

    private LaserPointerOps() {}

    public static boolean isPointer(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof LaserPointerItem;
    }

    @Nullable
    public static ItemStack held(LivingEntity entity) {
        if (entity == null) return null;
        ItemStack main = entity.getMainHandItem();
        if (isPointer(main)) return main;
        ItemStack off = entity.getOffhandItem();
        return isPointer(off) ? off : null;
    }

    public static boolean isOn(ItemStack stack) {
        return isPointer(stack) && stack.getOrCreateTag().getBoolean(NBT_ON);
    }

    public static int iff(ItemStack stack) {
        if (!isPointer(stack)) return 0;
        return IffRegistry.clamp(stack.getOrCreateTag().getInt(NBT_IFF));
    }

    public static int priority(ItemStack stack) {
        if (!isPointer(stack)) return 1;
        int p = stack.getOrCreateTag().getInt(NBT_PRI);
        if (p < 1 || p > 3) return 1;
        return p;
    }

    public static void setOn(ItemStack stack, boolean on) {
        if (!isPointer(stack)) return;
        stack.getOrCreateTag().putBoolean(NBT_ON, on);
    }

    public static void setConfig(ItemStack stack, int iff, int pri) {
        if (!isPointer(stack)) return;
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(NBT_IFF, IffRegistry.clamp(iff));
        tag.putInt(NBT_PRI, Mth.clamp(pri, 1, 3));
    }

    public static boolean toggle(ItemStack stack) {
        if (!isPointer(stack)) return false;
        boolean next = !isOn(stack);
        setOn(stack, next);
        return next;
    }
}
