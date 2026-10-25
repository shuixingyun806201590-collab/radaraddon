package com.verr1.taov.compact.copycat;

import com.simibubi.create.content.decoration.copycat.CopycatBlock;
import com.simibubi.create.foundation.item.ItemHelper;
import com.simibubi.create.foundation.item.ItemHelper.ExtractionCountMode;
import com.verr1.taov.TaovMod;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.TaovTags;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class CopycatCompact {
   public static final String COPYCATS_MODID = "copycats";
   public static final String SINGLE_STATE_KEY = "Item";
   private static CopycatCompacter compacter;

   public static void init() {
      if (ModList.get().isLoaded("copycats")) {
         try {
            Class<?> clazz = Class.forName("com.verr1.taov.compact.copycat.impl.CopycatCompactImpl");
            compacter = (CopycatCompacter)clazz.getDeclaredConstructor().newInstance();
         } catch (Exception var1) {
            TaovMod.LOGGER.error("Failed to initialize copycat compact", var1);
         }
      }
   }

   public static boolean isCopycat(@NotNull BlockState state) {
      return compacter != null ? compacter.isCopycat(state) : state.m_60734_() instanceof CopycatBlock;
   }

   public static boolean isMultiState(@NotNull BlockState state) {
      return compacter != null && compacter.isMultiState(state);
   }

   public static List<ItemStack> readContents(@NotNull BlockState state, @Nullable CompoundTag tag) {
      if (compacter != null) {
         return compacter.readContents(state, tag);
      } else if (tag != null && tag.m_128441_("Item")) {
         ItemStack content = ItemStack.m_41712_(tag.m_128469_("Item"));
         return content.m_41619_() ? List.of() : List.of(content);
      } else {
         return List.of();
      }
   }

   public static boolean doConsume(@NotNull BlockState state, @Nullable CompoundTag tag, @NotNull IItemHandler inv) {
      Map<Item, Integer> required = requiredItems(state, tag);

      for (Entry<Item, Integer> entry : required.entrySet()) {
         ItemStack probe = ItemHelper.extract(inv, it -> it.m_150930_(entry.getKey()), ExtractionCountMode.EXACTLY, entry.getValue(), true);
         if (probe.m_41619_()) {
            return false;
         }
      }

      for (Entry<Item, Integer> entryx : required.entrySet()) {
         ItemHelper.extract(inv, it -> it.m_150930_(entry.getKey()), ExtractionCountMode.EXACTLY, entryx.getValue(), false);
      }

      return true;
   }

   public static Map<Item, Integer> requiredItems(@NotNull BlockState state, @Nullable CompoundTag tag) {
      Map<Item, Integer> required = new LinkedHashMap<>();
      List<ItemStack> contents = readContents(state, tag);
      if (contents.isEmpty()) {
         required.merge(priceOf(ItemStack.f_41583_), 1, Integer::sum);
         return required;
      } else {
         for (ItemStack content : contents) {
            required.merge(priceOf(content), content.m_41613_(), Integer::sum);
         }

         return required;
      }
   }

   public static Item priceOf(@NotNull ItemStack content) {
      return !content.m_41619_() && !content.m_204117_(TaovTags.TaovItemTags.COPYCAT_REPAIRABLE) ? content.m_41720_() : (Item)TaovItems.REPAIR_SCRAP.get();
   }
}
