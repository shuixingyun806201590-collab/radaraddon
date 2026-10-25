package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public class SyncBlockEntityServerPacket extends SimplePacketBase {
   private final BlockPos pos;
   private final CompoundTag tag;

   public SyncBlockEntityServerPacket(BlockPos pos, CompoundTag tag) {
      this.tag = tag;
      this.pos = pos;
   }

   public SyncBlockEntityServerPacket(FriendlyByteBuf buf) {
      this.tag = buf.m_130260_();
      this.pos = buf.m_130135_();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130079_(this.tag);
      buffer.m_130064_(this.pos);
   }

   public boolean handle(Context context) {
      context.enqueueWork(
         () -> Optional.ofNullable(context.getSender())
               .<ServerLevel>map(ServerPlayer::m_284548_)
               .map(level -> level.m_7702_(this.pos))
               .filter(INetworkHandle.class::isInstance)
               .map(INetworkHandle.class::cast)
               .ifPresent(syncable -> syncable.handler().receiveSync(this.tag, context.getSender()))
      );
      return true;
   }
}
