package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ForbesAAGunBlock extends HorizontalDirectionalBlock implements IBE<ForbesAAGunBlockEntity> {
   public static final String ID = "forbes_aa_gun";
   public static final DirectionProperty HORIZONTAL_FACING = BlockStateProperties.f_61374_;
   public static final BooleanProperty ASSEMBLY_POWERED = BooleanProperty.m_61465_("assembly_powered");
   public static final BooleanProperty FIRE_POWERED = BooleanProperty.m_61465_("fire_powered");
   public static final DirectionProperty VERTICAL_DIRECTION = BlockStateProperties.f_155997_;

   public ForbesAAGunBlock(Properties properties) {
      super(properties);
      this.m_49959_(
         (BlockState)((BlockState)((BlockState)((BlockState)((BlockState)this.f_49792_.m_61090_()).m_61124_(HORIZONTAL_FACING, Direction.NORTH))
                  .m_61124_(ASSEMBLY_POWERED, false))
               .m_61124_(FIRE_POWERED, false))
            .m_61124_(VERTICAL_DIRECTION, Direction.DOWN)
      );
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level level,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand hand,
      @NotNull BlockHitResult hit
   ) {
      if (hand != InteractionHand.MAIN_HAND) {
         return InteractionResult.PASS;
      } else if (level.f_46443_) {
         return InteractionResult.SUCCESS;
      } else if (level.m_7702_(pos) instanceof ForbesAAGunBlockEntity gun) {
         if (player instanceof ServerPlayer serverPlayer) {
            if (player.m_6144_()) {
               gun.toggleAssembly();
               return InteractionResult.CONSUME;
            } else {
               gun.mount(serverPlayer);
               return InteractionResult.CONSUME;
            }
         } else {
            return InteractionResult.PASS;
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{HORIZONTAL_FACING, ASSEMBLY_POWERED, FIRE_POWERED, VERTICAL_DIRECTION});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)((BlockState)this.m_49966_().m_61124_(HORIZONTAL_FACING, context.m_8125_())).m_61124_(VERTICAL_DIRECTION, context.m_151260_());
   }

   public Class<ForbesAAGunBlockEntity> getBlockEntityClass() {
      return ForbesAAGunBlockEntity.class;
   }

   public BlockEntityType<? extends ForbesAAGunBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ForbesAAGunBlockEntity>)TaovMainBlockEntities.FORBES_AA_GUN.get();
   }
}
