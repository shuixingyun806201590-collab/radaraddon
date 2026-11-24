package com.verr1.taov.blocks.teams.team_palette_block;

import com.verr1.taov.index.TaovItems;
import com.verr1.taov.util.TaovBlockInteractionUtil;
import com.verr1.taov.util.TaovTeamUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

public class TeamPaletteBlock extends HorizontalDirectionalBlock {
   public static final String ID = "team_palette";

   public TeamPaletteBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult result) {
      if (level.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         PlayerTeam team = (PlayerTeam)player.m_5647_();
         if (team == null) {
            return InteractionResult.PASS;
         } else {
            ItemStack held = player.m_21120_(hand);
            if (held.m_41720_() == TaovItems.EMERALD_CHEQUE.get() && held.m_41613_() >= 1) {
               Vec3 hitVec = result.m_82450_();
               Vec3 relativeHitVec = new Vec3(
                  hitVec.f_82479_ - (double)pos.m_123341_(), hitVec.f_82480_ - (double)pos.m_123342_(), hitVec.f_82481_ - (double)pos.m_123343_()
               );
               Vec3 rotHitVec = TaovBlockInteractionUtil.rotateHitVec(relativeHitVec, (Direction)state.m_61143_(f_54117_));
               Vec3i hitIndex = new Vec3i((int)Math.floor(rotHitVec.f_82479_ / 0.25 + 1.0), 0, (int)Math.floor(rotHitVec.f_82481_ / 0.25 + 1.0));
               int hitColor = hitIndex.m_123341_() + 4 * (hitIndex.m_123343_() - 1) - 1;
               team.m_83351_(TaovTeamUtils.TEAM_COLORS.get(hitColor));
               held.m_41774_(1);
               level.m_5594_(null, pos, SoundEvents.f_12492_, SoundSource.BLOCKS, 1.0F, 1.0F);
               return InteractionResult.SUCCESS;
            } else {
               return InteractionResult.PASS;
            }
         }
      }
   }

   public VoxelShape m_5940_(BlockState p_220053_1_, BlockGetter p_220053_2_, BlockPos p_220053_3_, CollisionContext p_220053_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
   }

   public VoxelShape m_5939_(BlockState p_220071_1_, BlockGetter p_220071_2_, BlockPos p_220071_3_, CollisionContext p_220071_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }
}
