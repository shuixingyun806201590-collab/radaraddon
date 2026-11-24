package com.verr1.taov.items.room_tool;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.hotel.HotelBlockEntity;
import com.verr1.taov.foundation.island.room.RoomTypes;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class RoomToolItem extends Item {
   private static final String TAG_A = "CornerA";
   private static final String TAG_B = "CornerB";

   public RoomToolItem(Properties props) {
      super(props);
   }

   public static Optional<BlockPos> getCornerA(ItemStack stack) {
      return stack.m_41782_() && stack.m_41783_().m_128441_("CornerA")
         ? Optional.of((BlockPos)SerializeUtils.BLOCK_POS.deserialize(stack.m_41783_().m_128469_("CornerA")))
         : Optional.empty();
   }

   public static Optional<BlockPos> getCornerB(ItemStack stack) {
      return stack.m_41782_() && stack.m_41783_().m_128441_("CornerB")
         ? Optional.of((BlockPos)SerializeUtils.BLOCK_POS.deserialize(stack.m_41783_().m_128469_("CornerB")))
         : Optional.empty();
   }

   private static void setCornerA(ItemStack stack, BlockPos pos) {
      stack.m_41784_().m_128365_("CornerA", SerializeUtils.BLOCK_POS.serialize(pos));
   }

   private static void setCornerB(ItemStack stack, BlockPos pos) {
      stack.m_41784_().m_128365_("CornerB", SerializeUtils.BLOCK_POS.serialize(pos));
   }

   public static void clearCorners(ItemStack stack) {
      if (stack.m_41782_()) {
         CompoundTag tag = stack.m_41783_();
         tag.m_128473_("CornerA");
         tag.m_128473_("CornerB");
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Level level = context.m_43725_();
      if (level.f_46443_) {
         return InteractionResult.PASS;
      } else {
         Player player = context.m_43723_();
         if (player == null) {
            return InteractionResult.PASS;
         } else if (player.m_6144_()) {
            clearCorners(stack);
            player.m_213846_(Component.m_237115_("item.taov_core.room_tool.cleared"));
            return InteractionResult.CONSUME;
         } else {
            Direction face = context.m_43719_();
            BlockPos interior = context.m_8083_().m_121945_(face);
            Optional<BlockPos> a = getCornerA(stack);
            Optional<BlockPos> b = getCornerB(stack);
            if (level.m_7702_(context.m_8083_()) instanceof HotelBlockEntity hbe) {
               if (a.isPresent() && b.isPresent()) {
                  hbe.createNewRoom(a.get(), b.get(), RoomTypes.DORM);
               }

               return InteractionResult.CONSUME;
            } else {
               if (a.isEmpty()) {
                  setCornerA(stack, interior);
                  player.m_213846_(
                     Component.m_237110_("item.taov_core.room_tool.set_a", new Object[]{interior.m_123341_(), interior.m_123342_(), interior.m_123343_()})
                  );
               } else if (b.isEmpty()) {
                  setCornerB(stack, interior);
                  player.m_213846_(
                     Component.m_237110_("item.taov_core.room_tool.set_b", new Object[]{interior.m_123341_(), interior.m_123342_(), interior.m_123343_()})
                  );
               } else {
                  clearCorners(stack);
                  setCornerA(stack, interior);
                  player.m_213846_(
                     Component.m_237110_("item.taov_core.room_tool.reset_a", new Object[]{interior.m_123341_(), interior.m_123342_(), interior.m_123343_()})
                  );
               }

               return InteractionResult.CONSUME;
            }
         }
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (level.f_46443_) {
         return InteractionResultHolder.m_19098_(stack);
      } else {
         if (player.m_6144_()) {
            clearCorners(stack);
            player.m_213846_(Component.m_237115_("item.taov_core.room_tool.cleared"));
         }

         return InteractionResultHolder.m_19098_(stack);
      }
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      getCornerA(stack)
         .ifPresentOrElse(
            a -> tooltip.add(Component.m_237110_("item.taov_core.room_tool.corner_a", new Object[]{a.m_123341_(), a.m_123342_(), a.m_123343_()})),
            () -> tooltip.add(Component.m_237115_("item.taov_core.room_tool.corner_a_empty"))
         );
      getCornerB(stack)
         .ifPresentOrElse(
            b -> tooltip.add(Component.m_237110_("item.taov_core.room_tool.corner_b", new Object[]{b.m_123341_(), b.m_123342_(), b.m_123343_()})),
            () -> tooltip.add(Component.m_237115_("item.taov_core.room_tool.corner_b_empty"))
         );
   }
}
