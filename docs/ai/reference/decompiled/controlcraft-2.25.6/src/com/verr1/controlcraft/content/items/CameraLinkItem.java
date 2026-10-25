package com.verr1.controlcraft.content.items;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.screens.CameraCreateLinkScreen;
import com.verr1.controlcraft.content.gui.screens.CameraLinkScreen;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class CameraLinkItem extends Item {
   public CameraLinkItem(Properties p_41383_) {
      super(p_41383_);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayCreateLinkScreen(BlockPos pos) {
      ScreenOpener.open(new CameraCreateLinkScreen(pos));
   }

   @OnlyIn(Dist.CLIENT)
   public void displayLinkScreen() {
      ScreenOpener.open(new CameraLinkScreen(Component.m_237113_("Camera Link")));
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      if (!context.m_43725_().f_46443_) {
         return InteractionResult.SUCCESS;
      } else if (context.m_43724_() != InteractionHand.MAIN_HAND) {
         return InteractionResult.SUCCESS;
      } else {
         if (context.m_43725_().m_8055_(context.m_8083_()).m_60713_((Block)ControlCraftBlocks.CAMERA_BLOCK.get())) {
            this.displayCreateLinkScreen(context.m_8083_());
         } else {
            this.displayLinkScreen();
         }

         return InteractionResult.SUCCESS;
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (!level.f_46443_) {
         return super.m_7203_(level, player, hand);
      } else if (hand != InteractionHand.MAIN_HAND) {
         return super.m_7203_(level, player, hand);
      } else {
         this.displayLinkScreen();
         return InteractionResultHolder.m_19098_(player.m_21120_(hand));
      }
   }
}
