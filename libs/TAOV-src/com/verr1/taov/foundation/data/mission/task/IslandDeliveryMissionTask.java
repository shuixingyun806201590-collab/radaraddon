package com.verr1.taov.foundation.data.mission.task;

import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovNameUtils;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class IslandDeliveryMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public long islandKey = 0L;
   public String name1 = "";
   public String name2 = "";
   public ItemStack item;
   public int count;
   public int currentCount;

   public IslandDeliveryMissionTask(boolean completed) {
      super(completed);
   }

   public static IslandDeliveryMissionTask of(long islandKey, String name1, String name2, ItemStack item, int count) {
      IslandDeliveryMissionTask task = new IslandDeliveryMissionTask(false);
      task.islandKey = islandKey;
      task.name1 = name1;
      task.name2 = name2;
      task.item = item;
      task.count = count;
      task.currentCount = 0;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:island_delivery";
   }

   @Override
   public boolean addProgress(ItemStack stack, int count, long key, boolean isBuying) {
      if (this.completed) {
         return false;
      } else if (!isBuying) {
         return false;
      } else if (key != this.islandKey) {
         return false;
      } else if (stack.m_41720_() != this.item.m_41720_()) {
         return false;
      } else {
         this.currentCount += count;
         if (this.currentCount >= this.count) {
            this.completed = true;
         }

         return true;
      }
   }

   @Override
   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
      List<TaovIslandStatsData> islandList = TaovMathUtils.sampleWithoutReplacement(TaovIslandUtils.getIslandInRange(level, pos, 6000), 1);
      if (!islandList.isEmpty()) {
         TaovIslandStatsData island = islandList.get(0);
         this.islandKey = island.pos.m_121878_();
         this.name1 = island.name;
         this.name2 = island.second_name;
      }
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      if (showProgress) {
         text.add(
            Component.m_237110_(
               "screen.taov_core.mission.island_delivery.progress",
               new Object[]{TaovNameUtils.getDisplayName(this.name1, this.name2), this.currentCount, this.count, this.item.m_41611_()}
            )
         );
      } else {
         text.add(
            Component.m_237110_(
               "screen.taov_core.mission.island_delivery.desc",
               new Object[]{TaovNameUtils.getDisplayName(this.name1, this.name2), this.count, this.item.m_41611_()}
            )
         );
      }

      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128359_("name1", this.name1);
      tag.m_128359_("name2", this.name2);
      tag.m_128365_("stack", TaovSerializers.ITEM_STACK.serialize(this.item));
      tag.m_128405_("count", this.count);
      tag.m_128405_("currentCount", this.currentCount);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.islandKey = tag.m_128454_("islandKey");
      this.name1 = tag.m_128461_("name1");
      this.name2 = tag.m_128461_("name2");
      this.item = (ItemStack)TaovSerializers.ITEM_STACK.deserialize(tag.m_128469_("stack"));
      this.count = tag.m_128451_("count");
      this.currentCount = tag.m_128451_("currentCount");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      String itemStr = params.has("item") ? params.get("item").getAsString() : "minecraft:air";
      ResourceLocation itemId = new ResourceLocation(itemStr);
      Item item = (Item)BuiltInRegistries.f_257033_.m_7745_(itemId);
      ItemStack stack = new ItemStack(item);
      this.count = params.has("count") ? params.get("count").getAsInt() : 1;
      stack.m_41764_(1);
      if (params.has("nbt")) {
         String nbtStr = params.get("nbt").getAsString();
         if (!nbtStr.isEmpty()) {
            try {
               CompoundTag tag = TagParser.m_129359_(nbtStr);
               stack.m_41751_(tag);
            } catch (CommandSyntaxException var8) {
            }
         }
      }

      this.item = stack;
      this.currentCount = 0;
   }
}
