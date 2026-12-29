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

    /** 可用于付款的总额：船坞货款余额（卖船收入）+ 背包支票。 */
    public static long payable(PlayerYardProfile account, ServerPlayer player) {
        return Math.max(0, account.pendingBalance) + balanceInInventory(player.getInventory());
    }

    /**
     * 付款：先扣船坞货款余额，不够再扣背包支票。
     * 不够时什么都不扣、返回 false。退款请加回 {@code account.pendingBalance}。
     */
    public static boolean pay(PlayerYardProfile account, ServerPlayer player, int amount) {
        if (amount <= 0) return true;
        if (account.pendingBalance >= amount) {
            account.pendingBalance -= amount;
            return true;
        }
        if (payable(account, player) < amount) return false;
        long fromBalance = Math.min(Math.max(0, account.pendingBalance), amount);
        int rest = (int) (amount - fromBalance);
        if (rest > 0 && !tryTake(player, rest)) return false;
        account.pendingBalance -= fromBalance;
        return true;
    }

    /** 付款不足时的提示。 */
    public static String shortfall(PlayerYardProfile account, ServerPlayer player, int amount) {
        return "§c支票不足（需要 " + amount + "，货款余额 " + Math.max(0, account.pendingBalance)
                + " + 背包 " + balanceInInventory(player.getInventory()) + "）。背包装不下时用 /myship deposit 分次把支票存进货款余额";
    }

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

    /** 背包主栏还能装下多少点支票（空格按整组 stack 算）。 */
    public static long roomInInventory(Inventory inv) {
        Item cheque = chequeItem();
        Item stack = stackItem();
        if (!itemsPresent()) return 0;
        long room = 0;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty()) room += 64L * ShipYardConfig.STACK_TO_CHEQUE;
            else if (st.is(stack)) room += (long) Math.max(0, st.getMaxStackSize() - st.getCount()) * ShipYardConfig.STACK_TO_CHEQUE;
            else if (st.is(cheque)) room += Math.max(0, st.getMaxStackSize() - st.getCount());
        }
        return room;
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

    /** 点数掉在地上（挖战役载具残骸，10-21）：先 stack 再零散。 */
    public static void dropChequePoints(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, int amount) {
        if (amount <= 0 || !itemsPresent()) return;
        int stacks = amount / ShipYardConfig.STACK_TO_CHEQUE;
        int rem = amount % ShipYardConfig.STACK_TO_CHEQUE;
        while (stacks > 0) {
            int n = Math.min(stacks, 64);
            net.minecraft.world.level.block.Block.popResource(level, pos, new ItemStack(stackItem(), n));
            stacks -= n;
        }
        if (rem > 0) net.minecraft.world.level.block.Block.popResource(level, pos, new ItemStack(chequeItem(), rem));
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
