package com.verr1.taov.items.teams;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class TeamRequestFormItem extends Item {
   public TeamRequestFormItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResult m_6880_(ItemStack stack, Player player, LivingEntity entity, InteractionHand hand) {
      if (!player.m_6144_()) {
         return InteractionResult.PASS;
      } else if (entity instanceof Player host) {
         CompoundTag tag = stack.m_41784_();
         tag.m_128362_("member", player.m_20148_());
         tag.m_128362_("host", host.m_20148_());
         stack.m_41751_(tag);
         player.m_21008_(hand, stack);
         player.m_36335_().m_41524_(this, 20);
         return super.m_6880_(stack, player, entity, hand);
      } else {
         return InteractionResult.PASS;
      }
   }
}
