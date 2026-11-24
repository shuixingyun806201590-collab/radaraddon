package com.verr1.taov.blocks.research_institute;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.json.TechTree;
import com.verr1.taov.foundation.tech_tree.json.TechTreeUnits;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ResearchInstituteBlock extends HorizontalDirectionalBlock implements IBE<ResearchInstituteBlockEntity> {
   public static final String ID = "research_institute";

   public ResearchInstituteBlock(Properties p_52591_) {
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
      if (!level.f_46443_ && this.getBlockEntity(level, pos) instanceof ResearchInstituteBlockEntity rbe) {
         TaovTeamTechStorage techStorage = TaovTeamTechStorage.get((ServerLevel)level);
         String playerKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
         TaovTeamTechTreeData teamTech = techStorage.getOrCreate(playerKey);
         TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get((ServerLevel)level);
         TaovPlayerStatsData playerStats = playerStatsStorage.getOrCreate(playerKey);
         Optional<TechTree> treeOptional = TechTreeUnits.getTree(rbe.pool);
         if (treeOptional.isEmpty()) {
            return InteractionResult.FAIL;
         } else {
            Map<Long, AbstractTechUnit> tree = treeOptional.get().getMapAll();
            TaovNetworks.openResearchInstituteTo((ServerPlayer)player, pos, tree, playerKey, teamTech, rbe.pool, playerStats.playerLevel);
            return InteractionResult.SUCCESS;
         }
      } else {
         return super.m_6227_(state, level, pos, player, handIn, hit);
      }
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState oldState, Level level, BlockPos pos, BlockState newState, boolean p_60519_) {
      super.m_6810_(oldState, level, pos, newState, p_60519_);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<ResearchInstituteBlockEntity> getBlockEntityClass() {
      return ResearchInstituteBlockEntity.class;
   }

   public BlockEntityType<? extends ResearchInstituteBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ResearchInstituteBlockEntity>)TaovMainBlockEntities.RESEARCH_INSTITUTE.get();
   }
}
