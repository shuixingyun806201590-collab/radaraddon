package com.verr1.taov.blocks.gun.ammo;

import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.gun.single.GunBlockEntity;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.NotNull;

public class GunAmmoBlockItem extends BlockItem {
   public GunAmmoBlockItem(Block block, Properties property) {
      super(block, property);
   }

   @NotNull
   public InteractionResult m_6225_(@NotNull UseOnContext context) {
      Level world = context.m_43725_();
      BlockPos position = context.m_8083_();
      BlockState stateAtPos = world.m_8055_(position);
      Block blockAtPos = stateAtPos.m_60734_();
      ItemStack stack = context.m_43722_();
      Item ammoItem = stack.m_41720_();
      Player p = context.m_43723_();
      BlockEntity be = world.m_7702_(position);
      if (!(be instanceof GunBlockEntity)) {
         return super.m_6225_(context);
      } else if (world.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
               ClientOutliner.drawOutline(position, Color.MAGENTA.getRGB(), "gun_ammo_selection");
               if (p != null) {
                  p.m_213846_(Component.m_237113_("Gun Linked"));
               }
            });
         return InteractionResult.CONSUME;
      } else {
         CompoundTag beTag = new CompoundTag();
         beTag.m_128365_("location", SerializeUtils.BLOCK_POS.serialize(position));
         m_186338_(stack, (BlockEntityType)TaovWeaponBlockEntities.GUN.get(), beTag);
         return InteractionResult.CONSUME;
      }
   }
}
