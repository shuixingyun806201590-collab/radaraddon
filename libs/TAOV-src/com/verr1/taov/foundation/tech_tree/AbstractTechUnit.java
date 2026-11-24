package com.verr1.taov.foundation.tech_tree;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovMod;
import com.verr1.taov.index.TaovTechTypes;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public abstract class AbstractTechUnit {
   public static final Serializer<AbstractTechUnit> SER = SerializeUtils.of(AbstractTechUnit::serialize, AbstractTechUnit::deserialize);
   public String name;
   public TechCoordinate coordinate;
   public int cost;
   public List<TechCoordinate> prerequisites;
   public int requiredLevel;
   public ItemStack displayIcon = ItemStack.f_41583_;

   public AbstractTechUnit(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      this.name = name;
      this.coordinate = coord;
      this.cost = cost;
      this.prerequisites = prerequisites;
      this.requiredLevel = requiredLevel;
   }

   public abstract String typeId();

   protected void writeExtra(CompoundTag tag) {
   }

   protected void readExtra(CompoundTag tag) {
   }

   public void renderInGui(GuiGraphics g, int x, int y) {
   }

   public List<Component> getDisplayInfo() {
      return List.of();
   }

   public void onComplete(ServerLevel level, String playerKey) {
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("type", this.typeId());
      tag.m_128359_("name", this.name);
      tag.m_128365_("coord", TechCoordinate.SER.serialize(this.coordinate));
      tag.m_128405_("cost", this.cost);
      tag.m_128365_("prerequisites", SerializeUtils.ofList(TechCoordinate.SER).serialize(this.prerequisites));
      tag.m_128405_("requiredLevel", this.requiredLevel);
      tag.m_128365_("displayIcon", this.displayIcon.serializeNBT());
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static AbstractTechUnit deserialize(CompoundTag tag) {
      String type = tag.m_128461_("type");
      String name = tag.m_128461_("name");
      TechCoordinate coord = (TechCoordinate)TechCoordinate.SER.deserialize(tag.m_128469_("coord"));
      int cost = tag.m_128451_("cost");
      List<TechCoordinate> prerequisites = (List<TechCoordinate>)SerializeUtils.ofList(TechCoordinate.SER).deserialize(tag.m_128469_("prerequisites"));
      int requiredLevel = tag.m_128451_("requiredLevel");
      AbstractTechUnit unit = TaovTechTypes.create(type, name, coord, cost, prerequisites, requiredLevel);
      unit.displayIcon = ItemStack.m_41712_(tag.m_128469_("displayIcon"));
      unit.readExtra(tag.m_128469_("extra"));
      return unit;
   }

   public static ItemStack parseIconFromJson(JsonObject obj) {
      String itemStr = obj.has("item") ? obj.get("item").getAsString() : "minecraft:air";
      int count = obj.has("count") ? obj.get("count").getAsInt() : 1;
      Item item = (Item)BuiltInRegistries.f_257033_.m_7745_(new ResourceLocation(itemStr));
      ItemStack stack = new ItemStack(item, Math.max(1, count));
      if (obj.has("nbt")) {
         String nbtStr = obj.get("nbt").getAsString();
         if (!nbtStr.isBlank()) {
            try {
               stack.m_41751_(TagParser.m_129359_(nbtStr));
            } catch (CommandSyntaxException var7) {
               TaovMod.LOGGER.warn("[TaovTechTree] Bad SNBT in displayIcon for '{}': {}", itemStr, var7.getMessage());
            }
         }
      }

      return stack;
   }

   public AbstractTechUnit copy() {
      return (AbstractTechUnit)SER.deserialize(this.serialize());
   }
}
