package com.verr1.taov.foundation.tech_tree;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.verr1.taov.TaovMod;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class PurchaseableItemTechUnit extends AbstractTechUnit implements TechUnitJsonConfigurable {
   public ItemStack item = ItemStack.f_41583_;
   public int price;

   public PurchaseableItemTechUnit(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      super(name, coord, cost, prerequisites, requiredLevel);
   }

   public static String getId() {
      return "taov_core:purchaseable_item";
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDisplayInfo() {
      List<Component> info = new ArrayList<>();
      String prefix = "tech.taov_core";
      String nameKey = prefix + "." + this.name;
      if (I18n.m_118936_(nameKey)) {
         info.add(Component.m_237115_(prefix + "." + this.name));
      } else {
         info.add(this.item.m_41611_());
      }

      info.add(Component.m_237110_(prefix + ".cost", new Object[]{this.cost}));
      info.add(Component.m_237110_(prefix + ".required_level", new Object[]{this.requiredLevel}));
      info.add(Component.m_237110_(prefix + ".price", new Object[]{this.price}));
      String infoKey = prefix + "." + this.name + ".info";
      if (I18n.m_118936_(infoKey)) {
         info.add(Component.m_237115_(prefix + "." + this.name + ".info"));
      }

      return info;
   }

   public static PurchaseableItemTechUnit of(
      String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel, ItemStack item, int price
   ) {
      PurchaseableItemTechUnit unit = new PurchaseableItemTechUnit(name, coord, cost, prerequisites, requiredLevel);
      unit.item = item;
      unit.price = price;
      return unit;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("item", this.item.serializeNBT());
      tag.m_128405_("price", this.price);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.item = ItemStack.m_41712_(tag.m_128469_("item"));
      this.price = tag.m_128451_("price");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      String itemStr = JsonUtils.getString(params, "item", "minecraft:air");
      int count = JsonUtils.getInt(params, "count", 1);
      Item itemObj = (Item)BuiltInRegistries.f_257033_.m_7745_(new ResourceLocation(itemStr));
      this.item = new ItemStack(itemObj, Math.max(1, count));
      if (params.has("nbt")) {
         String nbtStr = params.get("nbt").getAsString();
         if (!nbtStr.isBlank()) {
            try {
               CompoundTag nbt = TagParser.m_129359_(nbtStr);
               this.item.m_41751_(nbt);
            } catch (CommandSyntaxException var7) {
               TaovMod.LOGGER.warn("[TaovTechTree] Bad SNBT for item '{}' in tech unit '{}': {}", new Object[]{itemStr, this.name, var7.getMessage()});
            }
         }
      }

      this.price = JsonUtils.getInt(params, "price", 10);
   }
}
