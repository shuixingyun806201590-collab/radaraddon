package com.verr1.taov.network.packets;

import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.verr1.taov.blocks.gun.machine.MachineGunOffsetScrollValueBehaviour;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent.Context;

public class MachineGunValueSettingsPacket {
   private final BlockPos pos;
   private final int row;
   private final int value;
   @Nullable
   private final InteractionHand interactHand;
   private final Direction side;
   private final boolean ctrlDown;
   private final boolean horizontal;

   public MachineGunValueSettingsPacket(
      BlockPos pos, int row, int value, @Nullable InteractionHand interactHand, Direction side, boolean ctrlDown, boolean horizontal
   ) {
      this.pos = pos;
      this.row = row;
      this.value = value;
      this.interactHand = interactHand;
      this.side = side;
      this.ctrlDown = ctrlDown;
      this.horizontal = horizontal;
   }

   public static void encode(MachineGunValueSettingsPacket packet, FriendlyByteBuf buffer) {
      buffer.m_130064_(packet.pos);
      buffer.m_130130_(packet.value);
      buffer.m_130130_(packet.row);
      buffer.writeBoolean(packet.interactHand != null);
      if (packet.interactHand != null) {
         buffer.writeBoolean(packet.interactHand == InteractionHand.MAIN_HAND);
      }

      buffer.m_130130_(packet.side.ordinal());
      buffer.writeBoolean(packet.ctrlDown);
      buffer.writeBoolean(packet.horizontal);
   }

   public static MachineGunValueSettingsPacket decode(FriendlyByteBuf buffer) {
      BlockPos pos = buffer.m_130135_();
      int value = buffer.m_130242_();
      int row = buffer.m_130242_();
      InteractionHand interactHand = null;
      if (buffer.readBoolean()) {
         interactHand = buffer.readBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
      }

      Direction side = Direction.values()[buffer.m_130242_()];
      boolean ctrlDown = buffer.readBoolean();
      boolean horizontal = buffer.readBoolean();
      return new MachineGunValueSettingsPacket(pos, row, value, interactHand, side, ctrlDown, horizontal);
   }

   public static void handle(MachineGunValueSettingsPacket packet, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(
         () -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
               if (BlockEntityBehaviour.get(
                  player.m_9236_(),
                  packet.pos,
                  packet.horizontal ? MachineGunOffsetScrollValueBehaviour.HORIZONTAL_TYPE : MachineGunOffsetScrollValueBehaviour.VERTICAL_TYPE
               ) instanceof ValueSettingsBehaviour valueSettingsBehaviour) {
                  if (packet.interactHand != null) {
                     valueSettingsBehaviour.onShortInteract(player, packet.interactHand, packet.side);
                  } else {
                     valueSettingsBehaviour.setValueSettings(player, new ValueSettings(packet.row, packet.value), packet.ctrlDown);
                  }
               }
            }
         }
      );
      context.setPacketHandled(true);
   }
}
