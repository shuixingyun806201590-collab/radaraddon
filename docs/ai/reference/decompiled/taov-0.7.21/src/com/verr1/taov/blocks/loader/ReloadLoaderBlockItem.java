package com.verr1.taov.blocks.loader;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ReloadLoaderBlockItem extends BlockItem {
   private static final String SRC_TAG = "ReloadSrcPositions";
   private static final String DEST_TAG = "ReloadDestPositions";
   private static final int MAX_LINKS = 64;

   public ReloadLoaderBlockItem(Block block, Properties properties) {
      super(block, properties);
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext ctx) {
      Level world = ctx.m_43725_();
      if (world.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         BlockPos pos = ctx.m_8083_();
         Player player = ctx.m_43723_();
         if (player != null && !player.m_6144_()) {
            BlockEntity blockEntity = world.m_7702_(pos);
            if (blockEntity == null) {
               return super.m_6225_(ctx);
            } else {
               ItemStack stack = ctx.m_43722_();
               boolean canLinkAsSrc = ReloadCapabilityAdapters.wrapSource(blockEntity) != null;
               boolean canLinkAsDest = ReloadCapabilityAdapters.wrapDestination(blockEntity) != null;
               if (!canLinkAsSrc && !canLinkAsDest) {
                  return super.m_6225_(ctx);
               } else {
                  ReloadLinkState state = cyclePosition(stack, pos, canLinkAsSrc, canLinkAsDest);
                  if (state == null) {
                     player.m_213846_(Component.m_237113_("Reload link list full"));
                  } else {
                     player.m_213846_(Component.m_237113_(describeState(pos, state)));
                  }

                  return InteractionResult.SUCCESS;
               }
            }
         } else {
            return super.m_6225_(ctx);
         }
      }
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level world, Player player, @NotNull InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (player.m_6144_()) {
         boolean hadSrc = stack.m_41784_().m_128441_("ReloadSrcPositions");
         boolean hadDest = stack.m_41784_().m_128441_("ReloadDestPositions");
         if (hadSrc || hadDest) {
            stack.m_41784_().m_128473_("ReloadSrcPositions");
            stack.m_41784_().m_128473_("ReloadDestPositions");
            player.m_213846_(Component.m_237113_("Reload links cleared"));
            return InteractionResultHolder.m_19090_(stack);
         }
      }

      return super.m_7203_(world, player, hand);
   }

   protected boolean m_7274_(@NotNull BlockPos pos, @NotNull Level level, @Nullable Player player, ItemStack itemStack, @NotNull BlockState state) {
      if (level.f_46443_) {
         return super.m_7274_(pos, level, player, itemStack, state);
      } else {
         List<BlockPos> srcPositions = readPositions(itemStack, "ReloadSrcPositions");
         List<BlockPos> destPositions = readPositions(itemStack, "ReloadDestPositions");
         Runnable updateTask = () -> BlockEntityGetter.getLevelBlockEntityAt(level, pos, ReloadLoaderBlockEntity.class).ifPresent(c -> {
               c.setSourceOffsets(srcPositions.stream().map(p -> p.m_121996_(pos)).toList());
               c.setDestinationOffsets(destPositions.stream().map(p -> p.m_121996_(pos)).toList());
            });
         itemStack.m_41784_().m_128473_("ReloadSrcPositions");
         itemStack.m_41784_().m_128473_("ReloadDestPositions");
         ControlCraftServer.SERVER_EXECUTOR.executeLater(updateTask, 2);
         return super.m_7274_(pos, level, player, itemStack, state);
      }
   }

   private static List<BlockPos> readPositions(ItemStack stack, String key) {
      ListTag selectedPositions = stack.m_41784_().m_128437_(key, 10);
      return selectedPositions.stream().map(tag -> (BlockPos)SerializeUtils.BLOCK_POS.deserialize((CompoundTag)tag)).toList();
   }

   @Nullable
   private static ReloadLinkState cyclePosition(ItemStack stack, BlockPos pos, boolean allowSource, boolean allowDestination) {
      List<BlockPos> sourcePositions = new ArrayList<>(readPositions(stack, "ReloadSrcPositions"));
      List<BlockPos> destinationPositions = new ArrayList<>(readPositions(stack, "ReloadDestPositions"));
      ReloadLinkState current = ReloadLinkState.of(sourcePositions.contains(pos), destinationPositions.contains(pos));
      ReloadLinkState next = current.next(allowSource, allowDestination);
      if (next.hasSource() && !sourcePositions.contains(pos) && sourcePositions.size() >= 64) {
         return null;
      } else if (next.hasDestination() && !destinationPositions.contains(pos) && destinationPositions.size() >= 64) {
         return null;
      } else {
         sourcePositions.removeIf(pos::equals);
         destinationPositions.removeIf(pos::equals);
         if (next.hasSource()) {
            sourcePositions.add(pos.m_7949_());
         }

         if (next.hasDestination()) {
            destinationPositions.add(pos.m_7949_());
         }

         writePositions(stack, "ReloadSrcPositions", sourcePositions);
         writePositions(stack, "ReloadDestPositions", destinationPositions);
         return next;
      }
   }

   private static void writePositions(ItemStack stack, String key, List<BlockPos> positions) {
      if (positions.isEmpty()) {
         stack.m_41784_().m_128473_(key);
      } else {
         ListTag serialized = new ListTag();
         positions.stream().map(SerializeUtils.BLOCK_POS::serialize).forEach(serialized::add);
         stack.m_41784_().m_128365_(key, serialized);
      }
   }

   private static String describeState(BlockPos pos, ReloadLinkState state) {
      return switch (state) {
         case NONE -> "Reload link cleared: " + pos.m_123344_();
         case SOURCE -> "Reload source linked: " + pos.m_123344_();
         case DESTINATION -> "Reload destination linked: " + pos.m_123344_();
         case BOTH -> "Reload source/destination linked: " + pos.m_123344_();
      };
   }
}
