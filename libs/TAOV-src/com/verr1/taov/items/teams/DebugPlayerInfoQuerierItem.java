package com.verr1.taov.items.teams;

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

public class DebugPlayerInfoQuerierItem extends Item {
   public DebugPlayerInfoQuerierItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         TaovPlayerStatsStorage statsStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerData = statsStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
         player.m_213846_(
            Component.m_237110_(
               "item.taov_core.debug_player_info_querier.msg", new Object[]{playerData.playerLevel, playerData.reputation, playerData.experience}
            )
         );
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      }
   }
}
