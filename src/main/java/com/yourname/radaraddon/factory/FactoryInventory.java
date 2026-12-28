package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class FactoryInventory {
    private FactoryInventory() {}
    private record Withdrawal(IItemHandler handler, int slot, ItemStack stack) {}

    static Map<String, Integer> available(ServerPlayer player, DispatchTerminalEntity port, Collection<String> ids) {
        Map<String, Integer> counts = new HashMap<>();
        for (String id : ids) counts.put(id, 0);
        scan(player, port, counts, null);
        return counts;
    }

    static boolean take(ServerPlayer player, DispatchTerminalEntity port, List<TechCatalog.Cost> costs, int qty) {
        Map<String, Integer> missing = new HashMap<>();
        for (TechCatalog.Cost cost : costs) {
            if (cost.count() <= 0 || cost.itemId() == null || cost.itemId().isBlank()) return false;
            long count = missing.getOrDefault(cost.itemId(), 0) + (long) cost.count() * qty;
            if (count > Integer.MAX_VALUE) return false;
            missing.put(cost.itemId(), (int) count);
        }

        List<Withdrawal> plan = new ArrayList<>();
        scan(player, port, missing, plan);
        if (!missing.isEmpty()) return false;

        List<Withdrawal> paid = new ArrayList<>();
        boolean complete = false;
        try {
            for (Withdrawal step : plan) {
                ItemStack want = step.stack();
                ItemStack got = step.handler().extractItem(step.slot(), want.getCount(), false);
                if (!got.isEmpty()) paid.add(new Withdrawal(step.handler(), step.slot(), got));
                if (got.getCount() != want.getCount() || !ItemStack.isSameItemSameTags(got, want)) return false;
            }
            complete = true;
            return true;
        } finally {
            if (!complete) {
                // A modded handler can change under a previous slot's callbacks. Refund what actually left it.
                for (int i = paid.size() - 1; i >= 0; i--) {
                    Withdrawal step = paid.get(i);
                    ItemStack left = step.handler().insertItem(step.slot(), step.stack(), false);
                    if (!left.isEmpty()) player.getInventory().placeItemBackInInventory(left);
                }
            }
        }
    }

    /** With no plan, totals are accumulated. With a plan, only simulated reservations are made. */
    private static void scan(ServerPlayer player, DispatchTerminalEntity port, Map<String, Integer> totals,
                             List<Withdrawal> plan) {
        if (port != null) {
            scan(port.ingredients(), totals, plan);
            Set<BlockPos> addresses = new HashSet<>();
            Set<IItemHandler> handlers = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Direction side : Direction.values()) {
                if (totals.isEmpty()) return;
                BlockPos pos = port.getBlockPos().relative(side);
                BlockEntity be = ExistingBlockEntities.get(player.serverLevel(), pos);
                if (be == null || be.isRemoved() || be instanceof DispatchTerminalEntity) continue;
                BlockPos key = storage(player, be);
                if (key == null || addresses.contains(key)) continue;
                IItemHandler handler = be.getCapability(ForgeCapabilities.ITEM_HANDLER, side.getOpposite()).orElse(null);
                if (handler != null && handlers.add(handler)) {
                    addresses.add(key);
                    scan(handler, totals, plan);
                }
            }
        }
        if (!totals.isEmpty()) scan(new PlayerMainInvWrapper(player.getInventory()), totals, plan);
    }

    private static void scan(IItemHandler handler, Map<String, Integer> totals, List<Withdrawal> plan) {
        int slots = Math.min(handler.getSlots(), 8192);
        for (int slot = 0; slot < slots && !totals.isEmpty(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            String id = String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()));
            Integer n = totals.get(id);
            if (n == null) continue;
            int limit = plan == null ? stack.getCount() : Math.min(n, stack.getCount());
            ItemStack test = handler.extractItem(slot, limit, true);
            if (test.isEmpty() || test.getCount() > limit || !ItemStack.isSameItemSameTags(stack, test)) continue;
            if (plan == null) totals.put(id, (int) Math.min(Integer.MAX_VALUE, (long) n + test.getCount()));
            else {
                plan.add(new Withdrawal(handler, slot, test.copy()));
                if (n == test.getCount()) totals.remove(id);
                else totals.put(id, n - test.getCount());
            }
        }
    }

    private static boolean accessible(ServerPlayer player, BlockEntity be) {
        return be != null && !be.isRemoved() && player.serverLevel().mayInteract(player, be.getBlockPos())
                && (!(be instanceof BaseContainerBlockEntity container) || container.canOpen(player));
    }

    /** Resolve multiblocks before asking their capability: getCapability can itself look up other chunks. */
    private static BlockPos storage(ServerPlayer player, BlockEntity be) {
        if (!accessible(player, be)) return null;
        BlockPos pos = be.getBlockPos();
        var state = be.getBlockState();
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            BlockEntity otherHalf = ExistingBlockEntities.get(player.serverLevel(), other);
            if (!accessible(player, otherHalf) || !otherHalf.getBlockState().is(state.getBlock())) return null;
            return pos.compareTo(other) < 0 ? pos : other;
        }
        if ("create:item_vault".equals(String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock()))))
            return Vault.loaded(player, be);
        return pos;
    }

    private static final class Vault {
        private static BlockPos loaded(ServerPlayer player, BlockEntity be) {
            if (!(be instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity vault)) return null;
            ServerLevel level = player.serverLevel();
            BlockPos pos = vault.getController();
            if (!(ExistingBlockEntities.get(level, pos) instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity root)
                    || !root.isController() || !accessible(player, root)) return null;
            int width = root.getWidth(), length = root.getHeight();
            if (width < 1 || width > 3 || length < 1 || length > 9) return null;
            boolean x = root.getMainConnectionAxis() == Direction.Axis.X;
            BlockPos last = pos.offset((x ? length : width) - 1, width - 1, (x ? width : length) - 1);
            boolean member = false;
            for (BlockPos cell : BlockPos.betweenClosed(pos, last)) {
                if (!(ExistingBlockEntities.get(level, cell) instanceof com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity part)
                        || !pos.equals(part.getController()) || !accessible(player, part)) return null;
                if (part == be) member = true;
            }
            return member ? pos : null;
        }
    }
}
