package com.verr1.taov.items.npc_tool;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.verr1.taov.blocks.training_institution.TrainingInstituteBlockEntity;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class NPCToolItem extends Item {
   private static final String TAG_UUIDS = "SelectedNPCs";
   public static final ResourceLocation SELECTION_ICON = new ResourceLocation("taov_core", "textures/display/icon_selected.png");
   public static final Set<UUID> CLIENT_SELECTED = new LinkedHashSet<>();

   public NPCToolItem(Properties props) {
      super(props);
   }

   public static List<UUID> getUUIDs(ItemStack stack) {
      List<UUID> list = new ArrayList<>();
      if (!stack.m_41782_()) {
         return list;
      } else {
         ListTag listTag = stack.m_41783_().m_128437_("SelectedNPCs", 8);

         for (int i = 0; i < listTag.size(); i++) {
            try {
               list.add(UUID.fromString(listTag.m_128778_(i)));
            } catch (IllegalArgumentException var5) {
            }
         }

         return list;
      }
   }

   private void setUUIDs(ItemStack stack, List<UUID> uuids) {
      ListTag listTag = new ListTag();

      for (UUID uuid : uuids) {
         listTag.add(StringTag.m_129297_(uuid.toString()));
      }

      stack.m_41784_().m_128365_("SelectedNPCs", listTag);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      List<UUID> uuids = getUUIDs(stack);
      if (!uuids.isEmpty()) {
         tooltip.add(Component.m_237113_("Selected NPCs: " + uuids.size()));
      }
   }

   public InteractionResult m_6880_(ItemStack stack, Player player, LivingEntity entity, InteractionHand hand) {
      if (entity instanceof BaseCrewNpc baseNpc) {
         ItemStack handItem = player.m_21120_(hand);
         UUID uuid = baseNpc.m_20148_();
         List<UUID> uuids = getUUIDs(handItem);
         if (uuids.contains(uuid)) {
            uuids.remove(uuid);
         } else {
            uuids.add(uuid);
         }

         this.setUUIDs(handItem, uuids);
         if (player.m_9236_().f_46443_) {
            if (CLIENT_SELECTED.contains(uuid)) {
               CLIENT_SELECTED.remove(uuid);
            } else {
               CLIENT_SELECTED.add(uuid);
            }
         }

         return InteractionResult.CONSUME;
      } else {
         return InteractionResult.PASS;
      }
   }

   public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
      Level level = context.m_43725_();
      BlockPos pos = context.m_8083_();
      BlockState state = level.m_8055_(pos);
      if (!level.f_46443_) {
         ServerLevel serverLevel = (ServerLevel)level;
         BlockEntity be = serverLevel.m_7702_(pos);
         ServerShip ship = this.getServerShipOn(serverLevel, pos);
         Vector3d base = new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_() + 1.0, (double)pos.m_123343_() + 0.5);
         if (ship != null) {
            base = ship.getTransform().getShipToWorld().transformPosition(base);
         }

         List<UUID> uuids = getUUIDs(stack);
         List<BaseCrewNpc> npcs = new ArrayList<>();
         uuids.removeIf(uuid -> {
            BaseCrewNpc npcx = this.findNpc(serverLevel, uuid);
            if (npcx != null) {
               npcx.isWorking = false;
               npcs.add(npcx);
               return false;
            } else {
               return true;
            }
         });
         this.setUUIDs(stack, uuids);
         if (!uuids.isEmpty()) {
            UUID first = uuids.get(0);
            BaseCrewNpc npc = this.findNpc(serverLevel, first);
            if (npc != null && npc.m_20182_().m_82531_(base.x, base.y, base.z) <= 8100.0) {
               if (npc.m_20089_() == Pose.SLEEPING) {
                  npc.getUp(level);
               }

               if (state.m_60734_() instanceof SeatBlock sb) {
                  SeatBlock.sitDown(level, pos, npc);
                  uuids.remove(first);
                  this.setUUIDs(stack, uuids);
                  return InteractionResult.CONSUME;
               }

               if (isAvailableBed(level, pos)) {
                  uuids.remove(first);
                  npc.sleepOnBed(level, getBedHeadPos(level, pos));
                  this.setUUIDs(stack, uuids);
                  return InteractionResult.CONSUME;
               }

               if (be instanceof TrainingInstituteBlockEntity tbe) {
                  tbe.addCrewToInstitute(npcs);
                  uuids.clear();
                  this.setUUIDs(stack, uuids);
                  return InteractionResult.CONSUME;
               }
            } else {
               uuids.remove(first);
            }
         }
      }

      return InteractionResult.PASS;
   }

   public InteractionResult m_6225_(UseOnContext context) {
      Level level = context.m_43725_();
      if (level.f_46443_) {
         return InteractionResult.CONSUME;
      } else {
         ItemStack stack = context.m_43722_();
         List<UUID> uuids = getUUIDs(stack);
         BlockPos pos = context.m_8083_();
         ServerLevel serverLevel = (ServerLevel)level;
         ServerShip ship = this.getServerShipOn(serverLevel, pos);
         List<BaseCrewNpc> npcs = new ArrayList<>();
         uuids.removeIf(uuid -> {
            BaseCrewNpc npcx = this.findNpc(serverLevel, uuid);
            if (npcx != null) {
               npcs.add(npcx);
               return false;
            } else {
               return true;
            }
         });
         this.setUUIDs(stack, uuids);
         if (uuids.isEmpty()) {
            return InteractionResult.CONSUME;
         } else {
            Vector3d base = new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_() + 1.0, (double)pos.m_123343_() + 0.5);
            if (ship != null) {
               base = ship.getTransform().getShipToWorld().transformPosition(base);
            }

            List<Vector3d> targets = squareFormationPositions(base, npcs.size());

            for (int i = 0; i < npcs.size(); i++) {
               BaseCrewNpc npc = npcs.get(i);
               Vector3d target = targets.get(i);
               if (npc.m_20089_() == Pose.SLEEPING) {
                  npc.getUp(level);
               }

               if (npc.m_20159_()) {
                  npc.m_8127_();
                  npc.m_6034_(target.x, target.y, target.z);
               } else {
                  npc.m_21573_().m_26519_(target.x, target.y, target.z, 1.5);
               }
            }

            return InteractionResult.CONSUME;
         }
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      List<UUID> uuids = getUUIDs(stack);
      if (uuids.isEmpty()) {
         return InteractionResultHolder.m_19098_(stack);
      } else if (player.m_6144_()) {
         uuids.clear();
         this.setUUIDs(stack, uuids);
         if (level.f_46443_) {
            CLIENT_SELECTED.clear();
         }

         return InteractionResultHolder.m_19096_(stack);
      } else {
         return InteractionResultHolder.m_19098_(stack);
      }
   }

   public static List<Vector3d> squareFormationPositions(Vector3d center, int count) {
      List<Vector3d> positions = new ArrayList<>();
      if (count == 0) {
         return positions;
      } else {
         int side = (int)Math.ceil(Math.sqrt((double)count));
         int spacing = 2;

         for (int i = 0; i < count; i++) {
            int col = i % side;
            int row = i / side;
            double ox = ((double)col - (double)(side - 1) / 2.0) * (double)spacing;
            double oz = ((double)row - (double)(side - 1) / 2.0) * (double)spacing;
            positions.add(new Vector3d(center.x + ox, center.y, center.z + oz));
         }

         return positions;
      }
   }

   public static boolean isAvailableBed(Level level, BlockPos bedPos) {
      BlockState state = level.m_8055_(bedPos);
      if (!(state.m_60734_() instanceof BedBlock)) {
         return false;
      } else {
         return !state.m_61138_(BedBlock.f_49441_) ? false : !(Boolean)state.m_61143_(BedBlock.f_49441_);
      }
   }

   public static BlockPos getBedHeadPos(Level level, BlockPos pos) {
      BlockState state = level.m_8055_(pos);
      if (!(state.m_60734_() instanceof BedBlock)) {
         return pos;
      } else {
         BedPart part = (BedPart)state.m_61143_(BedBlock.f_49440_);
         Direction facing = (Direction)state.m_61143_(BedBlock.f_54117_);
         return part == BedPart.HEAD ? pos : pos.m_121945_(facing);
      }
   }

   @Nullable
   private BaseCrewNpc findNpc(ServerLevel level, UUID uuid) {
      return level.m_8791_(uuid) instanceof BaseCrewNpc npc ? npc : null;
   }

   @Nullable
   public ServerShip getServerShipOn(ServerLevel level, BlockPos pos) {
      return VSGameUtilsKt.getShipObjectManagingPos(level, pos);
   }
}
