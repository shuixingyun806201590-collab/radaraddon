package com.verr1.taov.blocks.teams.team_renamer_block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.PlayerTeam;
import org.jetbrains.annotations.Nullable;

public class TeamRenamerBlock extends HorizontalDirectionalBlock {
   public static final String ID = "team_renamer";

   public TeamRenamerBlock(Properties p_52591_) {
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
            if (held.m_41720_() == Items.f_42656_) {
               Component name = held.m_41786_();
               team.m_83353_(name);
               held.m_41774_(1);
               level.m_5594_(null, pos, SoundEvents.f_12571_, SoundSource.BLOCKS, 1.0F, 1.0F);
            }

            return InteractionResult.SUCCESS;
         }
      }
   }

   public VoxelShape m_5940_(BlockState p_220053_1_, BlockGetter p_220053_2_, BlockPos p_220053_3_, CollisionContext p_220053_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
   }

   public VoxelShape m_5939_(BlockState p_220071_1_, BlockGetter p_220071_2_, BlockPos p_220071_3_, CollisionContext p_220071_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }
}
