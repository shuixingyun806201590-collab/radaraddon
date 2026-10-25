package com.verr1.taov.blocks.gun.machine;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

public class MachineGunBlock extends FullRotationBlock implements IBE<MachineGunBlockEntity>, ISignalHandler {
   public static final String ID = "machine_gun";
   public static final IntegerProperty PARALLEL_COUNT = IntegerProperty.m_61631_("parallel_count", 1, 3);

   public MachineGunBlock(Properties properties) {
      super(properties);
      this.m_49959_(
         (BlockState)((BlockState)((BlockState)((BlockState)this.m_49966_().m_61124_(f_52588_, Direction.SOUTH)).m_61124_(AXIS_ALONG_FIRST_COORDINATE, false))
               .m_61124_(FLIPPED, false))
            .m_61124_(PARALLEL_COUNT, 1)
      );
   }

   @Override
   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{PARALLEL_COUNT});
   }

   public Class<MachineGunBlockEntity> getBlockEntityClass() {
      return MachineGunBlockEntity.class;
   }

   public BlockEntityType<? extends MachineGunBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends MachineGunBlockEntity>)TaovWeaponBlockEntities.MACHINE_GUN.get();
   }

   public void m_6861_(
      @NotNull BlockState state, @NotNull Level worldIn, @NotNull BlockPos pos, @NotNull Block blockIn, @NotNull BlockPos fromPos, boolean isMoving
   ) {
      super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public void accept(Level level, BlockState blockState, BlockPos blockPos, Direction direction, int strength) {
      this.withBlockEntityDo(level, blockPos, be -> be.onRedstoneUpdate(strength));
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
      if (worldIn.f_46443_) {
         return InteractionResult.SUCCESS;
      } else if (handIn != InteractionHand.MAIN_HAND || player.m_6144_()) {
         return InteractionResult.PASS;
      } else if (player.m_21120_(handIn).m_41619_() && player instanceof ServerPlayer serverPlayer) {
         this.withBlockEntityDo(worldIn, pos, be -> be.openScreen(serverPlayer));
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   @Override
   public InteractionResult onWrenched(BlockState state, UseOnContext context) {
      if (context.m_43719_() == state.m_61143_(f_52588_)) {
         context.m_43725_().m_7731_(context.m_8083_(), (BlockState)state.m_61122_(PARALLEL_COUNT), 3);
         return InteractionResult.SUCCESS;
      } else {
         return super.onWrenched(state, context);
      }
   }

   public void m_6810_(@NotNull BlockState state, @NotNull Level world, @NotNull BlockPos pos, @NotNull BlockState newState, boolean isMoving) {
      if (state.m_60734_() != newState.m_60734_()) {
         this.withBlockEntityDo(world, pos, IInventoryHolder::dropInventory);
      }

      super.m_6810_(state, world, pos, newState, isMoving);
   }
}
