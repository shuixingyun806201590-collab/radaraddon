package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.blocks.NetworkBlockEntity;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;

public class ClientboundFieldSyncPacket extends SimplePacketBase {
   private final BlockPos pos;
   private final byte[] payload;

   public ClientboundFieldSyncPacket(BlockPos pos, byte[] payload) {
      this.pos = pos;
      this.payload = payload;
   }

   public ClientboundFieldSyncPacket(FriendlyByteBuf buf) {
      this.payload = buf.m_130052_();
      this.pos = buf.m_130135_();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130087_(this.payload);
      buffer.m_130064_(this.pos);
   }

   @OnlyIn(Dist.CLIENT)
   public boolean handle(Context context) {
      context.enqueueWork(
         () -> Optional.ofNullable(Minecraft.m_91087_().f_91073_)
               .map(level -> level.getExistingBlockEntity(this.pos))
               .filter(NetworkBlockEntity.class::isInstance)
               .map(NetworkBlockEntity.class::cast)
               .ifPresent(be -> be.clientboundFieldSync().receiveSync(this.payload))
      );
      return true;
   }
}
