package com.verr1.controlcraft.content.blocks.receiver;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class PeripheralInterfaceBlock extends DirectionalBlock implements IBE<PeripheralInterfaceBlockEntity> {
   public static final String ID = "receiver";

   public PeripheralInterfaceBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_});
      super.m_7926_(builder);
   }

   @OnlyIn(Dist.CLIENT)
   protected void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createPeripheralInterfaceScreen(pos));
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)this.m_49966_().m_61124_(f_52588_, context.m_43719_());
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(f_52588_));
   }

   public void m_6807_(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean isMoving) {
      if (!world.f_46443_) {
         ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> {
            if (world.getExistingBlockEntity(pos) instanceof PeripheralInterfaceBlockEntity receiver) {
               receiver.updateAttachedPeripheral();
            }
         }, 5);
      }
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.PASS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public void m_6861_(BlockState state, Level world, BlockPos pos, Block otherBlock, BlockPos neighborPos, boolean isMoving) {
      if (!world.f_46443_) {
         this.withBlockEntityDo(world, pos, PeripheralInterfaceBlockEntity::updateAttachedPeripheral);
      }
   }

   public Class<PeripheralInterfaceBlockEntity> getBlockEntityClass() {
      return PeripheralInterfaceBlockEntity.class;
   }

   public BlockEntityType<? extends PeripheralInterfaceBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends PeripheralInterfaceBlockEntity>)ControlCraftBlockEntities.RECEIVER_BLOCKENTITY.get();
   }
}
