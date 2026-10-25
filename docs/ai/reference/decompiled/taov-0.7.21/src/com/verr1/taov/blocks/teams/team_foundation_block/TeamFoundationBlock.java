package com.verr1.taov.blocks.teams.team_foundation_block;

import com.verr1.taov.index.TaovItems;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.scores.Scoreboard;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class TeamFoundationBlock extends HorizontalDirectionalBlock {
   public static final String ID = "team_foundation_block";

   public TeamFoundationBlock(Properties p_52591_) {
      super(p_52591_);
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level level,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else if (player.m_5647_() != null) {
         ServerLevel serverLevel = (ServerLevel)level;
         String teamKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
         Scoreboard scoreboard = level.m_6188_();
         PlayerTeam team = scoreboard.m_83489_(teamKey);
         List<String> playerNames = team.m_6809_().stream().toList();
         Map<String, Vec3> playerPositions = new HashMap<>();
         playerNames.forEach(playerName -> {
            Optional<ServerPlayer> popt = TaovTeamUtils.getPlayerByName(playerName, serverLevel);
            if (popt.isPresent()) {
               ServerPlayer p = popt.get();
               playerPositions.put(playerName, p.m_20182_());
            }
         });
         TaovNetworks.openTeamPageTo(
            (ServerPlayer)player, playerNames, teamKey, team.m_83364_(), pos, playerPositions, TeamFoundationInfoTransfer.createNew(teamKey, serverLevel)
         );
         return InteractionResult.PASS;
      } else {
         ItemStack stack = player.m_21120_(handIn);
         if (stack.m_41720_() == TaovItems.EMERALD_CHEQUE.get() && stack.m_41613_() >= 1) {
            stack.m_41774_(1);
            String teamId = TaovTeamUtils.createTeam((ServerPlayer)player);
            player.m_213846_(Component.m_237110_("teams.taov_core.create_team_success", new Object[]{teamId}));
         } else {
            player.m_213846_(Component.m_237115_("teams.taov_core.create_team_no_pay"));
         }

         return InteractionResult.PASS;
      }
   }

   public VoxelShape m_5940_(BlockState p_220053_1_, BlockGetter p_220053_2_, BlockPos p_220053_3_, CollisionContext p_220053_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
   }

   public VoxelShape m_5939_(BlockState p_220071_1_, BlockGetter p_220071_2_, BlockPos p_220071_3_, CollisionContext p_220071_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }
}
