package com.verr1.taov.items.economy_daily;

import com.verr1.taov.foundation.data.TaovWorldStatsData;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

public class OldEconomyDailyItem extends Item {
   public static final String WORLD_STATS_KEY = "TaovOldDaily";
   public static final String DAY_KEY = "TaovOldDailyDay";
   public static final String OLD_DAILY_LANG = "item.taov_core.old_economy_daily";

   public OldEconomyDailyItem(Properties props) {
      super(props);
   }

   public static void writeSnapshot(ItemStack stack, TaovWorldStatsData worldData) {
      CompoundTag tag = stack.m_41784_();
      tag.m_128365_("TaovOldDaily", worldData.serialize());
      tag.m_128405_("TaovOldDailyDay", worldData.days);
   }

   public static boolean hasSnapshot(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128441_("TaovOldDaily");
   }

   @Nullable
   public static TaovWorldStatsData readSnapshot(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128441_("TaovOldDaily") ? TaovWorldStatsData.deserialize(tag.m_128469_("TaovOldDaily")) : null;
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      if (!hasSnapshot(stack)) {
         tooltip.add(Component.m_237115_("item.taov_core.old_economy_daily.empty"));
      } else {
         int day = stack.m_41784_().m_128451_("TaovOldDailyDay");
         tooltip.add(Component.m_237110_("item.taov_core.old_economy_daily.day", new Object[]{String.valueOf(day)}));
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (!level.m_5776_()) {
         return InteractionResultHolder.m_19090_(stack);
      } else if (!hasSnapshot(stack)) {
         return InteractionResultHolder.m_19098_(stack);
      } else {
         player.m_6330_(SoundEvents.f_11713_, SoundSource.AMBIENT, 1.0F, 1.2F);
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> OldEconomyDailyItem.Client.doOpenScreen(stack));
         return InteractionResultHolder.m_19090_(stack);
      }
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(ItemStack stack) {
         TaovWorldStatsData worldData = OldEconomyDailyItem.readSnapshot(stack);
         if (worldData != null) {
            Minecraft.m_91087_().m_91152_(new OldEconomyDailyScreen(worldData));
         }
      }
   }
}
