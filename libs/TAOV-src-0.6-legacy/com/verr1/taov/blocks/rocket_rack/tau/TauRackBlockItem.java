package com.verr1.taov.blocks.rocket_rack.tau;

import com.simibubi.create.AllBlocks;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.registry.ControlCraftBlocks;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;

public class TauRackBlockItem extends BlockItem {
   public TauRackBlockItem(Block p_40565_, Properties p_40566_) {
      super(p_40565_, p_40566_.m_41487_(1));
   }

   @NotNull
   public InteractionResult m_6225_(@NotNull UseOnContext context) {
      Level world = context.m_43725_();
      BlockPos position = context.m_8083_();
      ItemStack stack = context.m_43722_();
      Player p = context.m_43723_();
      BlockState state = context.m_43725_().m_8055_(context.m_8083_());
      if (!AllBlocks.SEATS.contains(state.m_60734_()) && !state.m_60713_((Block)ControlCraftBlocks.CAMERA_BLOCK.get())) {
         return super.m_6225_(context);
      } else if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
               ClientOutliner.drawOutline(position, Color.MAGENTA.getRGB(), "tau_rack_link");
               if (p != null) {
                  p.m_213846_(Component.m_237113_("Seat Linked"));
               }
            });
         return InteractionResult.CONSUME;
      } else {
         CompoundTag beTag = new CompoundTag();
         beTag.m_128365_("location", SerializeUtils.BLOCK_POS.serialize(position));
         m_186338_(stack, (BlockEntityType)TaovWeaponBlockEntities.TAU.get(), beTag);
         return InteractionResult.CONSUME;
      }
   }
}
