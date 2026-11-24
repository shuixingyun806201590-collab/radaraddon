package com.verr1.taov.items.binder_tool;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.IWorkPos;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

public class BinderToolItem extends Item {
   private static final String TAG_CANNON_MOUNT = "CannonMountPos";
   private static final String TAG_SEAT = "SeatPos";
   private static final String TAG_FIRE_CONTROL = "FireControlPos";
   public static final ResourceLocation SEAT_ICON = new ResourceLocation("taov_core", "textures/display/icon_seat.png");
   public static final ResourceLocation MOUNT_ICON = new ResourceLocation("taov_core", "textures/display/icon_mount.png");

   public BinderToolItem(Properties props) {
      super(props);
   }

   public static List<BlockPos> getCannonMounts(ItemStack stack) {
      List<BlockPos> list = new ArrayList<>();
      if (!stack.m_41782_()) {
         return list;
      } else {
         ListTag listTag = stack.m_41783_().m_128437_("CannonMountPos", 10);

         for (int i = 0; i < listTag.size(); i++) {
            try {
               list.add((BlockPos)SerializeUtils.BLOCK_POS.deserialize(listTag.m_128728_(i)));
            } catch (IllegalArgumentException var5) {
            }
         }

         return list;
      }
   }

   private void setCannonMountPos(ItemStack stack, List<BlockPos> allPos) {
      ListTag listTag = new ListTag();

      for (BlockPos pos : allPos) {
         listTag.add(SerializeUtils.BLOCK_POS.serialize(pos));
      }

      stack.m_41784_().m_128365_("CannonMountPos", listTag);
   }

   public static List<BlockPos> getSeatPos(ItemStack stack) {
      List<BlockPos> list = new ArrayList<>();
      if (!stack.m_41782_()) {
         return list;
      } else {
         ListTag listTag = stack.m_41783_().m_128437_("SeatPos", 10);

         for (int i = 0; i < listTag.size(); i++) {
            try {
               list.add((BlockPos)SerializeUtils.BLOCK_POS.deserialize(listTag.m_128728_(i)));
            } catch (IllegalArgumentException var5) {
            }
         }

         return list;
      }
   }

   private void setSeatPos(ItemStack stack, List<BlockPos> allPos) {
      ListTag listTag = new ListTag();

      for (BlockPos pos : allPos) {
         listTag.add(SerializeUtils.BLOCK_POS.serialize(pos));
      }

      stack.m_41784_().m_128365_("SeatPos", listTag);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      List<BlockPos> fcPos = getCannonMounts(stack);
      List<BlockPos> seatPos = getSeatPos(stack);
      if (!fcPos.isEmpty()) {
         tooltip.add(Component.m_237113_("Cannon Mounts: " + fcPos.size()));
      }

      if (!seatPos.isEmpty()) {
         tooltip.add(Component.m_237113_("Seats: " + seatPos.size()));
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Level level = context.m_43725_();
      BlockPos pos = context.m_8083_();
      BlockState state = level.m_8055_(pos);
      Player player = context.m_43723_();
      if (player == null) {
         return InteractionResult.PASS;
      } else {
         List<BlockPos> seats = getSeatPos(stack);
         List<BlockPos> cannonMounts = getCannonMounts(stack);
         if (state.m_60734_() instanceof SeatBlock) {
            if (!seats.contains(pos)) {
               seats.add(pos);
            } else {
               seats.remove(pos);
            }

            this.setSeatPos(stack, seats);
            return InteractionResult.CONSUME;
         } else {
            BlockEntity be = level.m_7702_(pos);
            if (be instanceof CannonMountBlockEntity) {
               if (!cannonMounts.contains(pos)) {
                  cannonMounts.add(pos);
               } else {
                  cannonMounts.remove(pos);
               }

               this.setCannonMountPos(stack, cannonMounts);
               if (level.f_46443_) {
               }

               return InteractionResult.CONSUME;
            } else {
               if (!level.f_46443_) {
                  ServerLevel serverLevel = (ServerLevel)level;
                  BlockEntity serverBe = serverLevel.m_7702_(pos);
                  if (serverBe instanceof IWorkPos wps) {
                     if (!player.m_6144_()) {
                        List<BlockPos> fcWorkPos = wps.getAllWorkPos();

                        for (BlockPos seatPos : seats) {
                           if (!fcWorkPos.contains(seatPos)) {
                              fcWorkPos.add(seatPos);
                           }
                        }

                        player.m_213846_(Component.m_237113_("seats added"));
                     } else {
                        wps.setAllWorkPos(seats);
                        player.m_213846_(Component.m_237113_("seats force changed"));
                     }

                     seats.clear();
                     this.setSeatPos(stack, seats);
                  }

                  if (serverBe instanceof CannonControllerBlockEntity ccbe) {
                     if (!player.m_6144_()) {
                        for (BlockPos mountPos : cannonMounts) {
                           ccbe.add(mountPos);
                        }

                        player.m_213846_(Component.m_237113_("mounts added"));
                     } else {
                        ccbe.clearLinks();

                        for (BlockPos mountPos : cannonMounts) {
                           ccbe.add(mountPos);
                        }

                        player.m_213846_(Component.m_237113_("mounts force changed"));
                     }

                     ccbe.updateConnections();
                     cannonMounts.clear();
                     this.setCannonMountPos(stack, cannonMounts);
                     return InteractionResult.CONSUME;
                  }
               }

               return InteractionResult.PASS;
            }
         }
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (player.m_6144_()) {
         List<BlockPos> seatPos = getSeatPos(stack);
         List<BlockPos> cannonMounts = getCannonMounts(stack);
         seatPos.clear();
         cannonMounts.clear();
         this.setSeatPos(stack, seatPos);
         this.setCannonMountPos(stack, cannonMounts);
         return InteractionResultHolder.m_19096_(stack);
      } else {
         return InteractionResultHolder.m_19098_(stack);
      }
   }

   @Nullable
   public ServerShip getServerShipOn(ServerLevel level, BlockPos pos) {
      return VSGameUtilsKt.getShipObjectManagingPos(level, pos);
   }
}
