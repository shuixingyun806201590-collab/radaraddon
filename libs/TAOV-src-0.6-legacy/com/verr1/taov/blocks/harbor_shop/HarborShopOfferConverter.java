package com.verr1.taov.blocks.harbor_shop;

import com.verr1.taov.TaovMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public class HarborShopOfferConverter {
   public static ItemStack toStack(HarborShopOfferJson.StackJson in) {
      if (in != null && in.id != null && !in.id.isBlank() && !"minecraft:air".equals(in.id)) {
         Item item = (Item)ForgeRegistries.ITEMS.getValue(new ResourceLocation(in.id));
         if (item == null) {
            TaovMod.LOGGER.error("[TaovOffers] Unknown item id {}", in.id);
            return ItemStack.f_41583_;
         } else {
            int count = Math.max(1, in.count);
            ItemStack stack = new ItemStack(item, count);
            if (in.nbt != null && !in.nbt.isBlank()) {
               try {
                  CompoundTag tag = TagParser.m_129359_(in.nbt);
                  CompoundTag root = stack.m_41784_();
                  root.m_128391_(tag);
                  stack.m_41751_(root);
               } catch (Exception var6) {
                  TaovMod.LOGGER.error("Bad NBT for {}: {}", in.id, var6.toString());
               }
            }

            return stack;
         }
      } else {
         return ItemStack.f_41583_;
      }
   }

   public static HarborShopOffersV1 toOffer(HarborShopOfferJson j) {
      ItemStack in = toStack(j.input);
      ItemStack out = toStack(j.output);
      return new HarborShopOffersV1(in, out, j.stock, j.emeraldPrice, j.isCharging, false, j.requiredLevel, j.weight);
   }
}
