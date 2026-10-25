package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.links.computer.ComputerAuthorityMode;
import com.verr1.controlcraft.content.links.computer.ComputerAuthoritySnapshot;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;

public class ComputerAuthoritySyncPacket extends SimplePacketBase {
   private final BlockPos position;
   private final ComputerAuthoritySnapshot snapshot;

   public ComputerAuthoritySyncPacket(BlockPos position, ComputerAuthoritySnapshot snapshot) {
      this.position = position;
      this.snapshot = snapshot == null ? ComputerAuthoritySnapshot.none() : snapshot;
   }

   public ComputerAuthoritySyncPacket(FriendlyByteBuf buf) {
      this.position = buf.m_130135_();
      ComputerAuthorityMode mode = (ComputerAuthorityMode)buf.m_130066_(ComputerAuthorityMode.class);
      UUID ownerId = buf.readBoolean() ? buf.m_130259_() : null;
      long leaseExpireTick = buf.readLong();
      long token = buf.readLong();
      this.snapshot = new ComputerAuthoritySnapshot(mode, ownerId, leaseExpireTick, token);
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.position);
      buffer.m_130068_(this.snapshot.mode());
      buffer.writeBoolean(this.snapshot.ownerId() != null);
      if (this.snapshot.ownerId() != null) {
         buffer.m_130077_(this.snapshot.ownerId());
      }

      buffer.writeLong(this.snapshot.leaseExpireTick());
      buffer.writeLong(this.snapshot.token());
   }

   @OnlyIn(Dist.CLIENT)
   public boolean handle(Context context) {
      context.enqueueWork(
         () -> Optional.ofNullable(Minecraft.m_91087_().f_91073_)
               .flatMap(level -> BlockEntityGetter.getLevelBlockEntityAt(level, this.position, ComputerBlockEntity.class))
               .ifPresent(be -> be.receiveAuthoritySync(this.snapshot))
      );
      return true;
   }
}
