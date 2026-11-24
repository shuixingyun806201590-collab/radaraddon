package com.verr1.taov.items.experience_manual;

import com.verr1.taov.foundation.tooltip.TaovTooltip;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ExperienceManualItem extends Item {
   public ExperienceManualItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      TaovTooltip.appendExpManualInfo(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         ItemStack stack = player.m_21120_(hand);
         CompoundTag tag = stack.m_41783_();
         if (tag == null) {
            return InteractionResultHolder.m_19100_(stack);
         } else if (!tag.m_128441_("Exp")) {
            return InteractionResultHolder.m_19100_(stack);
         } else {
            double exp = tag.m_128459_("Exp");
            TaovTeamUtils.addExpForUpgrade((ServerPlayer)player, (ServerLevel)level, exp);
            player.m_213846_(Component.m_237110_("item.taov_core.experience_manual.msg", new Object[]{exp}));
            player.m_21120_(hand).m_41774_(1);
            return InteractionResultHolder.m_19090_(player.m_21120_(hand));
         }
      }
   }

   @NotNull
   public ItemStack m_7968_() {
      ItemStack stack = super.m_7968_();
      CompoundTag tag = stack.m_41784_();
      tag.m_128347_("Exp", 20.0);
      return stack;
   }
}
