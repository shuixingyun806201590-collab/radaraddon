package com.verr1.taov.blocks.radar;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovWeaponBlockEntities;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.radar.RadarResetPacket;
import com.verr1.taov.workers.ServerRadarTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class RadarBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<RadarBlockEntity> {
   public static final String ID = "radar";

   public RadarBlock(Properties p_54120_) {
      super(p_54120_);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public Class<RadarBlockEntity> getBlockEntityClass() {
      return RadarBlockEntity.class;
   }

   public BlockEntityType<? extends RadarBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends RadarBlockEntity>)TaovWeaponBlockEntities.RADAR.get();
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
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else if (!worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_()) {
         if (player.m_6144_()) {
            boolean tracked = ServerRadarTracker.trackOrDetrack(player.m_20148_(), WorldBlockPos.of(worldIn, pos));
            if (!tracked) {
               player.m_213846_(Component.m_237113_("untracked"));
               TaovNetworks.sendToPlayer(RadarResetPacket.DETRACK, (ServerPlayer)player);
            } else {
               player.m_213846_(Component.m_237113_("tracked"));
               this.withBlockEntityDo(worldIn, pos, be -> be.newTracker((ServerPlayer)player));
            }
         }

         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createRadarScreen(p));
   }
}
