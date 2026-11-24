package com.verr1.taov.items.safe_spot_upgrades;

import com.verr1.taov.blocks.safe_harbor.SafeHarborBlockEntity;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public class SafespotRangeUpgradeItem extends Item {
   public SafespotRangeUpgradeItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResult m_6225_(UseOnContext context) {
      Level level = context.m_43725_();
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else {
         BlockEntity be = level.m_7702_(context.m_8083_());
         Player player = context.m_43723_();
         if (be instanceof SafeHarborBlockEntity sbe) {
            TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
            TaovPlayerStatsData playerData = playerStorage.get(TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
            if (playerData == null) {
               player.m_213846_(Component.m_237115_("item.taov_core.safespot_upgrade.team_not_found"));
               return InteractionResult.PASS;
            } else {
               int currentRange = sbe.safeRange();
               if (currentRange > playerData.playerLevel * 100 + 200) {
                  player.m_213846_(Component.m_237115_("item.taov_core.safespot_upgrade.range_failure"));
                  return InteractionResult.PASS;
               } else {
                  TaovSafeSpotStorage storage = TaovSafeSpotStorage.get((ServerLevel)level);
                  TaovSafeSpotData data = storage.get(context.m_8083_());
                  data.harborLevel = Math.max(playerData.playerLevel, data.harborLevel);
                  sbe.updateRange(currentRange + 10 + 3000 / currentRange, data);
                  player.m_21120_(context.m_43724_()).m_41774_(1);
                  return InteractionResult.SUCCESS;
               }
            }
         } else {
            return super.m_6225_(context);
         }
      }
   }
}
