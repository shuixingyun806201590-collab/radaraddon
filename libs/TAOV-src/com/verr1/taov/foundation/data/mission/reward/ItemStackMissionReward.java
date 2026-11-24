package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class ItemStackMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public List<ItemStack> stacks = new ArrayList<>();

   public static ItemStackMissionReward of(List<ItemStack> stacks) {
      ItemStackMissionReward task = new ItemStackMissionReward();
      task.stacks = stacks;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:item_stack_reward";
   }

   @Override
   public List<ItemStack> getDisplayStacks() {
      return this.stacks;
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovTeamVaultStorage teamVaultStorage = TaovTeamVaultStorage.get(level);
      TaovTeamVaultData vaultData = teamVaultStorage.getOrCreate(team);
      vaultData.stacks.addAll(this.stacks);
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("stacks", SerializeUtils.ofList(TaovSerializers.ITEM_STACK).serialize(this.stacks));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.stacks = (List<ItemStack>)SerializeUtils.ofList(TaovSerializers.ITEM_STACK).deserialize(tag.m_128469_("stacks"));
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.stacks.clear();

      for (JsonElement el : params.has("stacks") ? params.getAsJsonArray("stacks") : new JsonArray()) {
         if (el.isJsonObject()) {
            JsonObject o = el.getAsJsonObject();
            String itemStr = o.has("item") ? o.get("item").getAsString() : "minecraft:air";
            ResourceLocation itemId = new ResourceLocation(itemStr);
            Item item = (Item)BuiltInRegistries.f_257033_.m_7745_(itemId);
            ItemStack stack = new ItemStack(item);
            int count = o.has("count") ? o.get("count").getAsInt() : 1;
            stack.m_41764_(Math.max(1, count));
            if (o.has("nbt")) {
               String nbtStr = o.get("nbt").getAsString();
               if (!nbtStr.isEmpty()) {
                  try {
                     CompoundTag tag = TagParser.m_129359_(nbtStr);
                     stack.m_41751_(tag);
                  } catch (CommandSyntaxException var13) {
                  }
               }
            }

            this.stacks.add(stack);
         }
      }
   }
}
