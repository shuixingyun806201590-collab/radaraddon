package com.verr1.taov.blocks.rocket_rack.multiple;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketBlockItem;
import com.simibubi.create.AllSoundEvents;
import com.verr1.taov.blocks.rocket_rack.hispeed_rocket.HiSpeedRocketBlockItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jetbrains.annotations.NotNull;

public class RocketPodTubeBlockItem extends BlockItem {
   public static final String REMAINS_TAG = "remains";
   public static final String TYPE_TAG = "type";

   public RocketPodTubeBlockItem(Block block, Properties itemProperty) {
      super(block, itemProperty.m_41487_(1));
   }

   @NotNull
   public InteractionResult m_6225_(@NotNull UseOnContext context) {
      Level world = context.m_43725_();
      BlockPos position = context.m_8083_();
      BlockState stateAtPos = world.m_8055_(position);
      Block blockAtPos = stateAtPos.m_60734_();
      ItemStack stack = context.m_43722_();
      Item tubeItem = stack.m_41720_();
      Player p = context.m_43723_();
      BlockEntity be = world.m_7702_(position);
      if (p == null) {
         return InteractionResult.PASS;
      } else if (be == null) {
         return InteractionResult.PASS;
      } else if (tubeItem instanceof RocketPodTubeBlockItem tube) {
         if (world.f_46443_) {
            return InteractionResult.PASS;
         } else if (!canLoad(blockAtPos.m_5456_())) {
            return InteractionResult.PASS;
         } else {
            List<ItemStack> drops = stateAtPos.m_287290_(
               new Builder((ServerLevel)world)
                  .m_287286_(LootContextParams.f_81463_, stack)
                  .m_287286_(LootContextParams.f_81460_, context.m_43720_())
                  .m_287286_(LootContextParams.f_81461_, stateAtPos)
                  .m_287286_(LootContextParams.f_81455_, p)
                  .m_287286_(LootContextParams.f_81462_, be)
            );
            ItemStack first = !drops.isEmpty() ? drops.get(0) : ItemStack.f_41583_;
            if (first.m_41619_()) {
               return InteractionResult.PASS;
            } else {
               ItemStack remains = tube.insert(stack, first, false);
               if (remains.m_41619_()) {
                  world.m_5594_(p, position, AllSoundEvents.CONTRAPTION_ASSEMBLE.getMainEvent(), SoundSource.BLOCKS, 100.0F, 40.0F);
                  world.m_7731_(position, Blocks.f_50016_.m_49966_(), 3);
                  world.m_7260_(position, stateAtPos, Blocks.f_50016_.m_49966_(), 3);
               }

               return InteractionResult.PASS;
            }
         }
      } else {
         return InteractionResult.PASS;
      }
   }

   public static boolean canLoad(Item toLoadItem) {
      return toLoadItem instanceof AbstractRackedRocketBlockItem || toLoadItem instanceof HiSpeedRocketBlockItem;
   }

   public ItemStack extract(ItemStack tubeStack, boolean simulate) {
      return this.getInternalInventory(tubeStack).pop(simulate);
   }

   public boolean isEmpty(ItemStack tubeStack) {
      return this.getInternalInventory(tubeStack).isEmpty();
   }

   public ItemStack insert(ItemStack tubeStack, ItemStack projectileStack, boolean simulate) {
      return this.getInternalInventory(tubeStack).push(projectileStack, simulate);
   }

   public List<BlockState> getRenderedStates(ItemStack tubeStack) {
      RocketPodInternalInventory inv = this.getInternalInventory(tubeStack);
      return inv.getRenderedStates();
   }

   public int size(ItemStack tubeStack) {
      RocketPodInternalInventory inv = this.getInternalInventory(tubeStack);
      return inv.size();
   }

   public RocketPodInternalInventory getInternalInventory(ItemStack tubeStack) {
      CompoundTag tag = tubeStack.m_41784_();
      if (!tag.m_128441_("pod_inv")) {
         tag.m_128365_("pod_inv", new CompoundTag());
      }

      CompoundTag invTag = tag.m_128469_("pod_inv");
      return RocketPodInternalInventory.deserialize(invTag);
   }
}
