package com.verr1.taov.items.instrument_of_challenge;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class InstrumentOfChallengeItem extends Item {
   public InstrumentOfChallengeItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         TaovPlayerStatsStorage playerDataStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerData = playerDataStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
         if (playerData.challengePeriod) {
            player.m_213846_(Component.m_237115_("message.taov_core.instrument_of_challenge.already_challenge"));
            return InteractionResultHolder.m_19100_(player.m_21120_(hand));
         } else if (playerData.playerLevel < 2) {
            player.m_213846_(Component.m_237115_("message.taov_core.instrument_of_challenge.not_enough_level"));
            return InteractionResultHolder.m_19098_(player.m_21120_(hand));
         } else {
            playerData.challengePeriod = true;
            playerDataStorage.m_77762_();
            player.m_213846_(Component.m_237115_("message.taov_core.instrument_of_challenge.success"));
            player.m_36335_().m_41524_(this, 1200);
            player.m_21120_(hand).m_41774_(1);
            return InteractionResultHolder.m_19090_(player.m_21120_(hand));
         }
      }
   }
}
