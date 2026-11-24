package com.verr1.taov.blocks.teams.application_desk_block;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.items.teams.TeamRequestFormItem;
import com.verr1.taov.util.TaovBlockInteractionUtil;
import com.verr1.taov.util.TaovTeamUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class ApplicationDeskBlock extends HorizontalDirectionalBlock implements IBE<ApplicationDeskBlockEntity> {
   public static final String ID = "application_desk";

   public ApplicationDeskBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult result) {
      if (level.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         ItemStack held = player.m_21120_(hand);
         Vec3 hitVec = result.m_82450_();
         Vec3 relativeHitVec = new Vec3(
            hitVec.f_82479_ - (double)pos.m_123341_(), hitVec.f_82480_ - (double)pos.m_123342_(), hitVec.f_82481_ - (double)pos.m_123343_()
         );
         Vec3 rotHitVec = TaovBlockInteractionUtil.rotateHitVec(relativeHitVec, (Direction)state.m_61143_(f_54117_));
         if (level.m_7702_(pos) instanceof ApplicationDeskBlockEntity abe) {
            if (rotHitVec.f_82479_ > 0.75 && rotHitVec.f_82481_ > 0.75) {
               ItemStack form = abe.inventory.getStackInSlot(0);
               if (form.m_41720_() instanceof TeamRequestFormItem) {
                  CompoundTag tag = form.m_41784_();
                  if (!tag.m_128441_("host") || !tag.m_128441_("member")) {
                     return InteractionResult.PASS;
                  }

                  Player host = level.m_46003_(tag.m_128342_("host"));
                  if (player != host) {
                     return InteractionResult.PASS;
                  }

                  Player member = level.m_46003_(tag.m_128342_("member"));
                  if (member == null) {
                     return InteractionResult.PASS;
                  }

                  if (TaovTeamUtils.joinTeam((ServerPlayer)member, (ServerPlayer)host)) {
                     abe.clearInventory();
                     level.m_5594_(null, pos, SoundEvents.f_12571_, SoundSource.BLOCKS, 1.0F, 1.0F);
                  }
               }
            } else if (held.m_41720_() instanceof TeamRequestFormItem) {
               abe.insertItem(held.m_41777_());
               held.m_41774_(1);
            } else if (held.m_41619_()) {
               player.m_21008_(hand, abe.extractItem());
            }
         }

         return InteractionResult.SUCCESS;
      }
   }

   public VoxelShape m_5940_(BlockState p_220053_1_, BlockGetter p_220053_2_, BlockPos p_220053_3_, CollisionContext p_220053_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);
   }

   public VoxelShape m_5939_(BlockState p_220071_1_, BlockGetter p_220071_2_, BlockPos p_220071_3_, CollisionContext p_220071_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<ApplicationDeskBlockEntity> getBlockEntityClass() {
      return ApplicationDeskBlockEntity.class;
   }

   public BlockEntityType<? extends ApplicationDeskBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ApplicationDeskBlockEntity>)TaovMainBlockEntities.APPLICATION_DESK.get();
   }
}
