package com.verr1.taov.items.defence_protocol;

import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Team;
import org.jetbrains.annotations.Nullable;

public class DefenceProtocolItem extends Item {
   public DefenceProtocolItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         Team team = player.m_5647_();
         if (team != null) {
            List<ServerPlayer> allPlayers = TaovTeamUtils.getOnlinePlayersInTeam(level.m_7654_(), TaovTeamUtils.getPlayerDataKey((ServerPlayer)player));
            allPlayers.forEach(p -> p.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SHIP_PROTECTION_EFFECT.get(), 6000, 0, false, false)));
         } else {
            player.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SHIP_PROTECTION_EFFECT.get(), 6000, 0, false, false));
         }

         player.m_213846_(Component.m_237115_("message.taov_core.defence_protocol.activate"));
         player.m_21120_(hand).m_41774_(1);
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      }
   }
}
