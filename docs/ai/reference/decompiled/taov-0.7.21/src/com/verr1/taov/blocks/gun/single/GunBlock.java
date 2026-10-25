package com.verr1.taov.blocks.gun.single;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class GunBlock extends FullRotationBlock implements IBE<GunBlockEntity>, ISignalHandler, ScreenBlock {
   public static final String ID = "gun";

   public GunBlock(Properties properties) {
      super(properties);
   }

   public Class<GunBlockEntity> getBlockEntityClass() {
      return GunBlockEntity.class;
   }

   public BlockEntityType<? extends GunBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends GunBlockEntity>)TaovWeaponBlockEntities.GUN.get();
   }

   public void m_6861_(
      @NotNull BlockState state, @NotNull Level worldIn, @NotNull BlockPos pos, @NotNull Block blockIn, @NotNull BlockPos fromPos, boolean isMoving
   ) {
      super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public void accept(Level level, BlockState blockState, BlockPos blockPos, Direction direction, int i) {
      this.withBlockEntityDo(level, blockPos, be -> be.onRedstoneUpdate(i));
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
      return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createNameOnlyScreen(p));
   }
}
