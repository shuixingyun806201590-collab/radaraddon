package com.verr1.taov.recipes;

import com.verr1.taov.index.TaovRecipies;
import com.verr1.taov.items.TradeStockItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public class StockRefreshRecipe extends CustomRecipe {
   public StockRefreshRecipe(ResourceLocation location) {
      super(location, CraftingBookCategory.MISC);
   }

   public boolean matches(CraftingContainer container, Level level) {
      ItemStack stock = ItemStack.f_41583_;

      for (int i = 0; i < container.m_6643_(); i++) {
         ItemStack stack = container.m_8020_(i);
         if (!stack.m_41619_()) {
            if (!(stack.m_41720_() instanceof TradeStockItem)) {
               return false;
            }

            if (!stock.m_41619_()) {
               return false;
            }

            stock = stack;
         }
      }

      return !stock.m_41619_();
   }

   public ItemStack assemble(CraftingContainer container, RegistryAccess access) {
      ItemStack stock = ItemStack.f_41583_;

      for (int i = 0; i < container.m_6643_(); i++) {
         ItemStack stack = container.m_8020_(i);
         if (!stack.m_41619_()) {
            if (!(stack.m_41720_() instanceof TradeStockItem)) {
               return ItemStack.f_41583_;
            }

            if (!stock.m_41619_()) {
               return ItemStack.f_41583_;
            }

            stock = stack;
         }
      }

      if (stock.m_41619_()) {
         return ItemStack.f_41583_;
      } else {
         ItemStack result = new ItemStack(stock.m_41720_(), 1);
         CompoundTag rawTag = stock.m_41783_();
         if (rawTag != null && rawTag.m_128441_("TradePos") && rawTag.m_128441_("PurchasePrice") && rawTag.m_128441_("TradeTime")) {
            CompoundTag resultTag = result.m_41784_();
            resultTag.m_128356_("TradePos", rawTag.m_128454_("TradePos"));
            resultTag.m_128405_("PurchasePrice", rawTag.m_128451_("PurchasePrice"));
            resultTag.m_128356_("TradeTime", rawTag.m_128454_("TradeTime"));
         }

         return result;
      }
   }

   public boolean m_8004_(int width, int height) {
      return width * height >= 2;
   }

   public RecipeSerializer<?> m_7707_() {
      return TaovRecipies.STOCK_REFRESH.getSerializer();
   }
}
