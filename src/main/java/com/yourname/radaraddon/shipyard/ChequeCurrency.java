package com.yourname.radaraddon.shipyard;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * taov_core 支票货币：1 stack = 9 cheque。
 */
public final class ChequeCurrency {

    private ChequeCurrency() {}

    public static Item chequeItem() {
        return BuiltInRegistries.ITEM.get(new ResourceLocation(ShipYardConfig.CHEQUE_ID));
    }

    public static Item stackItem() {
        return BuiltInRegistries.ITEM.get(new ResourceLocation(ShipYardConfig.CHEQUE_STACK_ID));
    }

    public static boolean itemsPresent() {
        Item c = chequeItem();
        Item s = stackItem();
        return c != null && s != null
                && BuiltInRegistries.ITEM.getKey(c).toString().equals(ShipYardConfig.CHEQUE_ID)
                && BuiltInRegistries.ITEM.getKey(s).toString().equals(ShipYardConfig.CHEQUE_STACK_ID);
    }

    /** 背包内支票总点数 */
    public static int balanceInInventory(Inventory inv) {
        Item cheque = chequeItem();
        Item stack = stackItem();
        if (!itemsPresent()) return 0;
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            if (st.is(cheque)) total += st.getCount();
            else if (st.is(stack)) total += st.getCount() * ShipYardConfig.STACK_TO_CHEQUE;
        }
        return total;
    }

    public static boolean tryTake(ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        if (!itemsPresent()) return false;
        Inventory inv = player.getInventory();
        if (balanceInInventory(inv) < amount) return false;

        Item cheque = chequeItem();
        Item stack = stackItem();
        int need = amount;

        // 先扣单张
        for (int i = 0; i < inv.getContainerSize() && need > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(cheque)) continue;
            int take = Math.min(need, st.getCount());
            st.shrink(take);
            need -= take;
        }
        // 再拆 stack
        for (int i = 0; i < inv.getContainerSize() && need > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(stack)) continue;
            while (need > 0 && !st.isEmpty()) {
                st.shrink(1);
                int value = ShipYardConfig.STACK_TO_CHEQUE;
                if (need >= value) {
                    need -= value;
                } else {
                    int refund = value - need;
                    need = 0;
                    giveChequePoints(player, refund);
                }
            }
        }
        return need == 0;
    }

    /** 发点数到背包（优先合成 stack） */
    public static void giveChequePoints(ServerPlayer player, int amount) {
        if (amount <= 0 || !itemsPresent()) return;
        Item cheque = chequeItem();
        Item stack = stackItem();
        int stacks = amount / ShipYardConfig.STACK_TO_CHEQUE;
        int rem = amount % ShipYardConfig.STACK_TO_CHEQUE;
        while (stacks > 0) {
            int n = Math.min(stacks, 64);
            ItemStack st = new ItemStack(stack, n);
            if (!player.getInventory().add(st)) {
                player.drop(st, false);
            }
            stacks -= n;
        }
        if (rem > 0) {
            ItemStack st = new ItemStack(cheque, rem);
            if (!player.getInventory().add(st)) {
                player.drop(st, false);
            }
        }
    }
}
