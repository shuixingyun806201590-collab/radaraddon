package com.verr1.taov.blocks.cannon_companion;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import org.jetbrains.annotations.Nullable;

public class CannonCompanionBlock extends FullRotationBlock implements IBE<CannonCompanionBlockEntity> {
   public static final String ID = "cannon_companion";

   public CannonCompanionBlock(Properties p_49795_) {
      super(p_49795_);
   }

   public Class<CannonCompanionBlockEntity> getBlockEntityClass() {
      return CannonCompanionBlockEntity.class;
   }

   public BlockEntityType<? extends CannonCompanionBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends CannonCompanionBlockEntity>)TaovWeaponBlockEntities.CANNON_COMPANION.get();
   }

   public void m_6807_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      super.m_6807_(state, level, pos, newState, isMoving);
      if (level.m_7702_(pos) instanceof CannonCompanionBlockEntity ccb) {
         ccb.setMountOnPlace();
      }
   }

   @Nullable
   @Override
   public BlockState m_5573_(BlockPlaceContext context) {
      Direction clickedFace = context.m_43719_();
      BlockPos mountPos = context.m_8083_().m_121945_(clickedFace.m_122424_());
      if (context.m_43725_().m_7702_(mountPos) instanceof ICannonAccess cannonMountBE) {
         Direction mountFacing = cannonMountBE.taovmod$facing();
         Direction toMount = clickedFace.m_122424_();
         if (mountFacing.m_122434_() != toMount.m_122434_()) {
            Direction d0True = switch (mountFacing) {
               case SOUTH, NORTH, UP, DOWN -> Direction.WEST;
               case EAST, WEST -> Direction.UP;
               default -> throw new IncompatibleClassChangeError();
            };

            Direction d0False = switch (mountFacing) {
               case SOUTH, NORTH -> Direction.UP;
               case UP, DOWN -> Direction.NORTH;
               case EAST -> Direction.SOUTH;
               case WEST -> Direction.NORTH;
               default -> throw new IncompatibleClassChangeError();
            };
            boolean alignFirst = toMount == d0True || toMount == d0True.m_122424_();
            Direction d0 = alignFirst ? d0True : d0False;
            boolean flipped = toMount == d0.m_122424_();
            return (BlockState)((BlockState)((BlockState)this.m_49966_().m_61124_(f_52588_, mountFacing.m_122424_()))
                  .m_61124_(AXIS_ALONG_FIRST_COORDINATE, alignFirst))
               .m_61124_(FLIPPED, flipped);
         }
      }

      return (BlockState)super.m_5573_(context).m_61124_(f_52588_, context.m_8125_().m_122424_());
   }
}
