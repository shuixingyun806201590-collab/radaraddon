package com.verr1.taov.recipes;

import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.TaovRecipies;
import com.verr1.taov.items.economy_daily.EconomyDailyItem;
import com.verr1.taov.items.economy_daily.OldEconomyDailyItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;

public class OldEconomyDailyRecipe extends CustomRecipe {
   public OldEconomyDailyRecipe(ResourceLocation location) {
      super(location, CraftingBookCategory.MISC);
   }

   private static ItemStack findSingleDaily(CraftingContainer container) {
      ItemStack daily = ItemStack.f_41583_;

      for (int i = 0; i < container.m_6643_(); i++) {
         ItemStack stack = container.m_8020_(i);
         if (!stack.m_41619_()) {
            if (!(stack.m_41720_() instanceof EconomyDailyItem)) {
               return ItemStack.f_41583_;
            }

            if (!daily.m_41619_()) {
               return ItemStack.f_41583_;
            }

            daily = stack;
         }
      }

      return daily;
   }

   public boolean matches(CraftingContainer container, Level level) {
      return !findSingleDaily(container).m_41619_();
   }

   public ItemStack assemble(CraftingContainer container, RegistryAccess access) {
      if (findSingleDaily(container).m_41619_()) {
         return ItemStack.f_41583_;
      } else {
         ItemStack result = new ItemStack((ItemLike)TaovItems.OLD_ECONOMY_DAILY.get(), 1);
         MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
         if (server == null) {
            return result;
         } else {
            ServerLevel overworld = server.m_129880_(Level.f_46428_);
            if (overworld == null) {
               return result;
            } else {
               OldEconomyDailyItem.writeSnapshot(result, TaovWorldStatsStorage.get(overworld).getOrCreate(0L));
               return result;
            }
         }
      }
   }

   public boolean m_8004_(int width, int height) {
      return width * height >= 1;
   }

   public RecipeSerializer<?> m_7707_() {
      return TaovRecipies.OLD_ECONOMY_DAILY.getSerializer();
   }
}
