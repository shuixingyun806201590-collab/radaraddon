package com.verr1.taov.blocks.vault_claimer;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

public class VaultClaimerBlock extends HorizontalDirectionalBlock implements IBE<VaultClaimerBlockEntity> {
   public static final String ID = "vault_claimer";

   public VaultClaimerBlock(Properties p_52591_) {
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
      super.m_6227_(state, level, pos, player, handIn, hit);
      if (!level.m_5776_()) {
         if (player.m_6144_()) {
            String team = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
            VaultClaimerBlockEntity vcbe = (VaultClaimerBlockEntity)level.m_7702_(pos);
            if (vcbe != null) {
               player.m_213846_(Component.m_237115_("message.taov_core.vault_claimer.set_team"));
               vcbe.setTeam(team);
            }
         } else {
            VaultClaimerBlockEntity vcbe = (VaultClaimerBlockEntity)level.m_7702_(pos);
            if (vcbe != null) {
               ServerLevel sLevel = (ServerLevel)level;
               TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(sLevel);
               TaovTeamVaultData vaultData = vaultStorage.get(vcbe.getTeam());
               if (vaultData == null) {
                  return InteractionResult.PASS;
               }

               TaovNetworks.openVaultClaimerTo((ServerPlayer)player, vaultData, vcbe.getTeam(), vcbe.hasChestBehind(), pos);
            }
         }
      }

      return InteractionResult.SUCCESS;
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6861_(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean isMoving) {
      super.m_6861_(state, level, pos, neighborBlock, neighborPos, isMoving);
      boolean hasSignal = level.m_276867_(pos);
      if (hasSignal) {
         VaultClaimerBlockEntity lsbe = (VaultClaimerBlockEntity)level.m_7702_(pos);
         lsbe.trySalvage();
      }
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<VaultClaimerBlockEntity> getBlockEntityClass() {
      return VaultClaimerBlockEntity.class;
   }

   public BlockEntityType<? extends VaultClaimerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends VaultClaimerBlockEntity>)TaovMainBlockEntities.VAULT_CLAIMER.get();
   }
}
