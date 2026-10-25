package com.verr1.taov.items.experience_manual;

import com.verr1.taov.blocks.training_institution.TrainingContext;
import com.verr1.taov.blocks.training_institution.TrainingInstituteBlockEntity;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.foundation.tooltip.TaovTooltip;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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

   private boolean isLookingAtCrewNpc(Player player) {
      double reach = 4.5;
      Vec3 eyePos = player.m_146892_();
      Vec3 lookEnd = eyePos.m_82549_(player.m_20154_().m_82490_(reach));
      AABB searchBox = new AABB(eyePos, lookEnd).m_82400_(1.0);
      return !player.m_9236_().m_6443_(BaseCrewNpc.class, searchBox, e -> e.m_20191_().m_82371_(eyePos, lookEnd).isPresent()).isEmpty();
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else if (this.isLookingAtCrewNpc(player)) {
         return InteractionResultHolder.m_19098_(player.m_21120_(hand));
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

   public InteractionResult m_6880_(ItemStack stack, Player player, LivingEntity entity, InteractionHand hand) {
      if (entity instanceof BaseCrewNpc npc) {
         CrewProperties crew = npc.crewProperties;
         int maxLevel = crew.profession.getMaxProfessionLevel(crew.crewAttributes);
         if (crew.professionLevel >= maxLevel) {
            return InteractionResult.PASS;
         } else {
            CompoundTag tag = stack.m_41783_();
            if (tag == null) {
               return InteractionResult.PASS;
            } else if (!tag.m_128441_("Exp")) {
               return InteractionResult.PASS;
            } else {
               TrainingContext context = TrainingInstituteBlockEntity.getExperienceForUpgrade(
                  crew.professionLevel, (double)crew.experience, 3.0 * tag.m_128459_("Exp")
               );
               crew.professionLevel = Math.min(context.toLevel(), maxLevel);
               crew.experience = context.expLeft();
               player.m_21120_(hand).m_41774_(1);
               return InteractionResult.CONSUME;
            }
         }
      } else {
         return InteractionResult.PASS;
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
