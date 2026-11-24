package com.verr1.taov.items.welder;

import com.simibubi.create.foundation.item.ItemHelper;
import com.verr1.taov.foundation.schematic.TaovSchematic;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.TaovTags;
import com.verr1.taov.index.blocks.TaovMainBlocks;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class WelderRule {
   public static final List<Supplier<Block>> unWeldable = List.of(TaovMainBlocks.SCHEMATIC_ANCHOR::get);

   public static WelderItem.WeldResult doWelderRepairment(
      List<Pair<BlockPos, TaovSchematic.BlockItemResult>> collected, ServerPlayer player, RepairContext context
   ) {
      ServerLevel level = player.m_284548_();
      Inventory inv = player.m_150109_();
      InvWrapper invW = new InvWrapper(inv);
      AtomicInteger restoreCount = new AtomicInteger(0);

      for (Pair<BlockPos, TaovSchematic.BlockItemResult> pair : collected) {
         BlockPos absPosition = ((BlockPos)pair.getFirst()).m_121955_(context.newAnchor());
         BlockState current = level.m_8055_(absPosition);
         if (current.m_60795_() && !isUnweldable(current)) {
            TaovSchematic.BlockItemResult result = (TaovSchematic.BlockItemResult)pair.getSecond();
            BlockState state = result.state();
            CompoundTag tag = result.tag();
            Runnable restore = () -> {
               restore(level, absPosition, state, tag);
               restoreCount.getAndIncrement();
            };
            if (player.m_7500_()) {
               restore.run();
            } else {
               boolean consumeResult = doConsume(state, tag, invW);
               if (consumeResult) {
                  restore.run();
               }
            }
         }
      }

      return new WelderItem.WeldResult(restoreCount.get());
   }

   public static boolean consumeByCannon(@NotNull BlockState state, @Nullable CompoundTag tag, @NotNull IItemHandler inv) {
      if (state.m_204336_(TaovTags.TaovBlockTags.MONOMATERIAL_COPYCAT) && tag != null && tag.m_128441_("Item")) {
         ItemStack content = ItemStack.m_41712_(tag.m_128469_("Item"));
         if (!content.m_204117_(TaovTags.TaovItemTags.COPYCAT_REPAIRABLE) && content != ItemStack.f_41583_) {
            ItemStack copycatExtracted = ItemHelper.extract(inv, it -> it.m_150930_(content.m_41720_()), 1, false);
            return !copycatExtracted.m_41619_();
         } else {
            ItemStack extracted = ItemHelper.extract(inv, it -> it.m_150930_((Item)TaovItems.REPAIR_SCRAP.get()), 1, false);
            return !extracted.m_41619_();
         }
      } else {
         ItemStack extracted = ItemStack.f_41583_;
         if (state.m_204336_(TaovTags.TaovBlockTags.REPAIRABLE_CHEAP)) {
            extracted = ItemHelper.extract(inv, it -> it.m_150930_((Item)TaovItems.REPAIR_SCRAP.get()), 1, false);
         } else if (state.m_204336_(TaovTags.TaovBlockTags.REPAIRABLE_EXPENSIVE)) {
            extracted = ItemHelper.extract(inv, it -> it.m_150930_((Item)TaovItems.REPAIR_MECHANISM.get()), 1, false);
         }

         if (extracted.m_41619_()) {
            extracted = ItemHelper.extract(inv, it -> it.m_150930_(new ItemStack(state.m_60734_()).m_41720_()), 1, false);
         }

         return !extracted.m_41619_();
      }
   }

   public static boolean doConsume(@NotNull BlockState state, @Nullable CompoundTag tag, @NotNull InvWrapper playerInv) {
      if (state.m_204336_(TaovTags.TaovBlockTags.MONOMATERIAL_COPYCAT) && tag != null && tag.m_128441_("Item")) {
         ItemStack content = ItemStack.m_41712_(tag.m_128469_("Item"));
         if (!content.m_204117_(TaovTags.TaovItemTags.COPYCAT_REPAIRABLE) && content != ItemStack.f_41583_) {
            ItemStack copycatExtracted = ItemHelper.extract(playerInv, it -> it.m_150930_(content.m_41720_()), 1, false);
            return !copycatExtracted.m_41619_();
         } else {
            ItemStack extracted = ItemHelper.extract(playerInv, it -> it.m_150930_((Item)TaovItems.REPAIR_SCRAP.get()), 1, false);
            return !extracted.m_41619_();
         }
      } else {
         ItemStack extracted = ItemStack.f_41583_;
         if (state.m_204336_(TaovTags.TaovBlockTags.REPAIRABLE_CHEAP)) {
            extracted = ItemHelper.extract(playerInv, it -> it.m_150930_((Item)TaovItems.REPAIR_SCRAP.get()), 1, false);
         } else if (state.m_204336_(TaovTags.TaovBlockTags.REPAIRABLE_EXPENSIVE)) {
            extracted = ItemHelper.extract(playerInv, it -> it.m_150930_((Item)TaovItems.REPAIR_MECHANISM.get()), 1, false);
         }

         if (extracted.m_41619_()) {
            extracted = ItemHelper.extract(playerInv, it -> it.m_150930_(new ItemStack(state.m_60734_()).m_41720_()), 1, false);
         }

         return !extracted.m_41619_();
      }
   }

   public static boolean isUnweldable(BlockState state) {
      return unWeldable.stream().anyMatch(b -> state.m_60713_(b.get()));
   }

   public static void restore(@NotNull ServerLevel level, @NotNull BlockPos absPosition, @NotNull BlockState state, @Nullable CompoundTag tag) {
      level.m_46597_(absPosition, state);
      if (tag != null && state.m_204336_(TaovTags.TaovBlockTags.REPAIR_NBT)) {
         BlockEntity be = level.m_7702_(absPosition);
         if (be != null) {
            be.m_142466_(tag);
         }
      }
   }

   public static void restore(@NotNull ServerLevel level, @NotNull BlockPos absPosition, @NotNull BlockState state) {
      level.m_46597_(absPosition, state);
   }
}
