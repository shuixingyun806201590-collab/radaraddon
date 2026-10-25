package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.content.contraptions.Contraption;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AutocannonBreechBlock;
import rbasamoyai.createbigcannons.index.CBCAutocannonMaterials;

public class ForbesBreechBlock extends AutocannonBreechBlock {
   public static final String ID = "forbes_breech";
   public static final BooleanProperty HAS_MAGAZINE = BooleanProperty.m_61465_("has_magazine");

   public ForbesBreechBlock(Properties properties) {
      super(properties, CBCAutocannonMaterials.STEEL);
      this.m_49959_((BlockState)this.m_49966_().m_61124_(HAS_MAGAZINE, false));
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{HAS_MAGAZINE});
   }

   public Class<AbstractAutocannonBreechBlockEntity> getBlockEntityClass() {
      return ForbesBreechBlockEntity.class;
   }

   public BlockEntityType<? extends AbstractAutocannonBreechBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AbstractAutocannonBreechBlockEntity>)TaovMainBlockEntities.FORBES_BREECH.get();
   }

   public AbstractMountedCannonContraption getCannonContraption() {
      return new ForbesMountedAutocannonContraption();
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
      if (level.m_7702_(pos) instanceof ForbesBreechBlockEntity breech) {
         ItemStack held = player.m_21120_(hand);
         if (ForbesMagazineAccess.hasMagazine(held) && !breech.hasMagazine()) {
            if (!level.f_46443_) {
               ItemStack inserted = held.m_41620_(1);
               breech.setMagazineAndUpdateState(inserted);
               level.m_5594_(null, pos, SoundEvents.f_12011_, SoundSource.BLOCKS, 0.7F, 1.15F);
            }

            return InteractionResult.m_19078_(level.f_46443_);
         } else if (player.m_6144_() && held.m_41619_() && breech.hasMagazine()) {
            if (!level.f_46443_) {
               ItemStack removed = breech.getMagazine().m_41777_();
               breech.setMagazineAndUpdateState(ItemStack.f_41583_);
               giveOrDrop(player, removed, Vec3.m_82512_(pos), level);
               level.m_5594_(null, pos, SoundEvents.f_12012_, SoundSource.BLOCKS, 0.7F, 1.1F);
            }

            return InteractionResult.m_19078_(level.f_46443_);
         } else {
            return InteractionResult.PASS;
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public boolean onInteractWhileAssembled(
      Player player,
      BlockPos localPos,
      Direction side,
      InteractionHand hand,
      Level level,
      Contraption contraption,
      BlockEntity blockEntity,
      StructureBlockInfo info,
      PitchOrientedContraptionEntity poce
   ) {
      if (blockEntity instanceof ForbesBreechBlockEntity breech) {
         ItemStack held = player.m_21120_(hand);
         Vec3 interactionVec = poce.toGlobalVector(Vec3.m_82512_(localPos), 0.0F);
         if (ForbesMagazineAccess.hasMagazine(held) && !breech.hasMagazine()) {
            if (!level.f_46443_) {
               ItemStack inserted = held.m_41620_(1);
               breech.setMagazine(inserted);
               ForbesBreechBlockEntity.syncContraptionMagazineState(breech, poce, localPos);
               level.m_6263_(
                  null, interactionVec.f_82479_, interactionVec.f_82480_, interactionVec.f_82481_, SoundEvents.f_12011_, SoundSource.BLOCKS, 0.7F, 1.15F
               );
            }

            return true;
         } else if (player.m_6144_() && held.m_41619_() && breech.hasMagazine()) {
            if (!level.f_46443_) {
               ItemStack removed = breech.getMagazine().m_41777_();
               breech.setMagazine(ItemStack.f_41583_);
               ForbesBreechBlockEntity.syncContraptionMagazineState(breech, poce, localPos);
               giveOrDrop(player, removed, interactionVec, level);
               level.m_6263_(
                  null, interactionVec.f_82479_, interactionVec.f_82480_, interactionVec.f_82481_, SoundEvents.f_12012_, SoundSource.BLOCKS, 0.7F, 1.1F
               );
            }

            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void giveOrDrop(Player player, ItemStack stack, Vec3 pos, Level level) {
      if (!stack.m_41619_()) {
         if (!player.m_36356_(stack)) {
            ItemEntity item = new ItemEntity(level, pos.f_82479_, pos.f_82480_, pos.f_82481_, stack);
            item.m_32061_();
            item.m_266426_(player.m_20148_());
            level.m_7967_(item);
         }
      }
   }
}
