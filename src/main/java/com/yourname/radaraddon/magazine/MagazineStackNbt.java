package com.yourname.radaraddon.magazine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * 弹药库槽位上限可到上千，原版 ItemStack.save 的 Count 只有一个字节（≥128 读回会变负/清空）。
 * 每个槽位条目旁边另存整数 BigCount；读档时有就优先用它，旧档没有则按原样读。
 */
public final class MagazineStackNbt {

    public static final String BIG_COUNT = "BigCount";

    private MagazineStackNbt() {}

    /** 包在 ItemStackHandler.serializeNBT() 结果上。 */
    public static CompoundTag writeCounts(ItemStackHandler handler, CompoundTag serialized) {
        if (serialized == null || !serialized.contains("Items", Tag.TAG_LIST)) return serialized;
        ListTag list = serialized.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= handler.getSlots()) continue;
            int count = handler.getStackInSlot(slot).getCount();
            if (count > Byte.MAX_VALUE) {
                entry.putInt(BIG_COUNT, count);
                // 字节 Count 保持为正，旧版本读到也至少不会整栈清空。
                entry.putByte("Count", Byte.MAX_VALUE);
            }
        }
        return serialized;
    }

    /** 在 ItemStackHandler.deserializeNBT(nbt) 之后调用。 */
    public static void readCounts(ItemStackHandler handler, CompoundTag nbt) {
        if (nbt == null || !nbt.contains("Items", Tag.TAG_LIST)) return;
        ListTag list = nbt.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.contains(BIG_COUNT, Tag.TAG_INT)) continue;
            int slot = entry.getInt("Slot");
            if (slot < 0 || slot >= handler.getSlots()) continue;
            int big = entry.getInt(BIG_COUNT);
            if (big <= 0) continue;
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            // getStackInSlot 返回槽内实例，直接改数量，不触发 onContentsChanged。
            stack.setCount(big);
        }
    }
}
