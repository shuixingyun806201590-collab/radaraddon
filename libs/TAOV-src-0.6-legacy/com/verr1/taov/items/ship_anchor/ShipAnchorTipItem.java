package com.verr1.taov.items.ship_anchor;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.foundation.item.TooltipHelper;
import com.simibubi.create.foundation.item.TooltipHelper.Palette;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ShipAnchorTipItem extends Item {
   public ShipAnchorTipItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext context) {
      Level level = context.m_43725_();
      Player player = context.m_43723_();
      if (!level.m_5776_()) {
         ServerLevel serverLevel = (ServerLevel)level;
         ServerShip ship = this.getServerShipOn(serverLevel, context.m_8083_());
         BlockPos pos = player.m_20097_();
         boolean hasSafeSpot = TaovIslandUtils.getSafespotAt(pos, serverLevel).isEmpty();
         if (ship == null) {
            return InteractionResult.PASS;
         } else {
            long shipId = ship.getId();
            if (AIServer.MANAGER.isAI(shipId)) {
               player.m_6469_(serverLevel.m_269111_().m_269425_(), 10.0F);
               return InteractionResult.PASS;
            } else {
               String shipSlug = ship.getSlug();
               Vector3dc shipPos = ship.getTransform().getPositionInWorld();
               double shipMass = ship.getInertiaData().getMass();
               String playerWord;
               if (!ship.isStatic()) {
                  ship.setStatic(true);
                  playerWord = "warshiparise.ship_anchor_tip.anchor_msg_set";
               } else {
                  ship.setStatic(false);
                  playerWord = "warshiparise.ship_anchor_tip.anchor_msg_unset";
               }

               if (player != null) {
                  if (hasSafeSpot) {
                     player.m_36335_().m_41524_(this, 300);
                  } else {
                     player.m_36335_().m_41524_(this, 4500);
                  }

                  ItemStack stack = context.m_43722_();
                  stack.m_41622_(1, player, p -> p.m_21190_(context.m_43724_()));
                  AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(serverLevel, new Vec3i((int)shipPos.x(), (int)shipPos.y(), (int)shipPos.z()));
                  Component msg = Component.m_237110_(playerWord, new Object[]{shipSlug});
                  player.m_213846_(msg);
               }

               return InteractionResult.SUCCESS;
            }
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      Palette palette = Palette.STANDARD_CREATE;
      String key1 = stack.m_41778_() + ".tooltip";
      tooltip.addAll(TooltipHelper.cutStringTextComponent(I18n.m_118938_(key1, new Object[0]), palette.primary(), palette.highlight(), 1));
      super.m_7373_(stack, level, tooltip, flag);
   }

   @javax.annotation.Nullable
   protected Ship getShipOn(Level level, BlockPos pos) {
      return ValkyrienSkies.getShipManagingBlock(level, pos);
   }

   @javax.annotation.Nullable
   public ServerShip getServerShipOn(ServerLevel level, BlockPos pos) {
      if (level.f_46443_) {
         return null;
      } else {
         ServerShip ship = VSGameUtilsKt.getShipObjectManagingPos(level, pos);
         return ship;
      }
   }
}
