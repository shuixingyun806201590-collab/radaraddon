package com.verr1.taov.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

public class TaovLootUtils {
   public static List<ItemStack> rollChestLoot(ServerLevel level, ResourceLocation lootId, Vec3 origin) {
      LootTable table = level.m_7654_().m_278653_().m_278676_(lootId);
      LootParams params = new Builder(level).m_287286_(LootContextParams.f_81460_, origin).m_287235_(LootContextParamSets.f_81411_);
      List<ItemStack> out = new ArrayList<>();
      table.m_287276_(params, level.m_213780_().m_188505_(), out::add);
      return out;
   }

   public static void rollIntoHandler(ServerLevel level, ResourceLocation lootId, BlockPos origin, IItemHandler target) {
      LootTable table = level.m_7654_().m_278653_().m_278676_(lootId);
      Builder b = new Builder(level).m_287286_(LootContextParams.f_81460_, Vec3.m_82512_(origin));
      LootParams params = b.m_287235_(LootContextParamSets.f_81411_);
      List<ItemStack> rolls = table.m_287195_(params);
      addContentToInv(level, origin, target, rolls);
   }

   public static void addContentToInv(ServerLevel level, BlockPos origin, IItemHandler target, List<ItemStack> source) {
      for (ItemStack stack : source) {
         if (!stack.m_41619_()) {
            ItemStack remain = ItemHandlerHelper.insertItemStacked(target, stack, false);
            if (!remain.m_41619_()) {
               Containers.m_18992_(level, (double)origin.m_123341_() + 0.5, (double)origin.m_123342_() + 0.5, (double)origin.m_123343_() + 0.5, remain);
            }
         }
      }
   }

   public static boolean rollIntoPlayerInventory(ServerLevel serverLevel, Player player, String idStr, boolean dropIfFull) {
      if (idStr != null && !idStr.isBlank()) {
         ResourceLocation lootId = ResourceLocation.m_135820_(idStr);
         List<ItemStack> rolls = rollChestLoot(serverLevel, lootId, player.m_20182_());
         if (rolls.isEmpty()) {
            return true;
         } else {
            for (ItemStack it : rolls) {
               if (!it.m_41619_()) {
                  boolean inserted = player.m_150109_().m_36054_(it);
                  if (!inserted && dropIfFull) {
                     player.m_36176_(it, false);
                  }
               }
            }

            return true;
         }
      } else {
         return false;
      }
   }
}
