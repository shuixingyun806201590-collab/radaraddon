package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public class ComputerAuthorityRequestPacket extends SimplePacketBase {
   private final BlockPos position;

   public ComputerAuthorityRequestPacket(BlockPos position) {
      this.position = position;
   }

   public ComputerAuthorityRequestPacket(FriendlyByteBuf buf) {
      this.position = buf.m_130135_();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.position);
   }

   public boolean handle(Context context) {
      context.enqueueWork(
         () -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
               BlockEntityGetter.getLevelBlockEntityAt(sender.m_284548_(), this.position, ComputerBlockEntity.class)
                  .ifPresent(be -> be.requestNetworkAuthority(sender));
            }
         }
      );
      return true;
   }
}
