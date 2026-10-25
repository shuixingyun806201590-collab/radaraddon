package com.verr1.taov.blocks.gun.ammo;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

public class GunAmmoBlock extends FullRotationBlock implements IBE<GunAmmoBlockEntity> {
   public static final String ID = "gun_ammo";

   public GunAmmoBlock(Properties properties) {
      super(properties);
   }

   public Class<GunAmmoBlockEntity> getBlockEntityClass() {
      return GunAmmoBlockEntity.class;
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level worldIn,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
      if (worldIn.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         if (stack.m_41619_()) {
            this.withBlockEntityDo(worldIn, pos, be -> be.openScreen((ServerPlayer)player));
         }

         return InteractionResult.PASS;
      }
   }

   public void m_6810_(@NotNull BlockState state, @NotNull Level world, @NotNull BlockPos blockPos, @NotNull BlockState state1, boolean p_60519_) {
      this.withBlockEntityDo(world, blockPos, IInventoryHolder::dropInventory);
      super.m_6810_(state, world, blockPos, state1, p_60519_);
   }

   public BlockEntityType<? extends GunAmmoBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends GunAmmoBlockEntity>)TaovWeaponBlockEntities.GUN_AMMO.get();
   }
}
