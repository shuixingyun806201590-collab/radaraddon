package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.blocks.NetworkBlockEntity;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public class RequestClientboundFieldSyncPacket extends SimplePacketBase {
   private final BlockPos pos;
   private final ArrayList<NetworkKey> requests = new ArrayList<>();

   public RequestClientboundFieldSyncPacket(BlockPos pos, List<NetworkKey> requests) {
      this.pos = pos;
      this.requests.addAll(requests);
   }

   public RequestClientboundFieldSyncPacket(FriendlyByteBuf buf) {
      this.pos = buf.m_130135_();
      int size = buf.m_130242_();

      for (int i = 0; i < size; i++) {
         this.requests.add(NetworkKey.create(buf.m_130277_()));
      }
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.pos);
      buffer.m_130130_(this.requests.size());

      for (NetworkKey request : this.requests) {
         buffer.m_130070_(request.m_7912_());
      }
   }

   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         if (context.getSender() != null) {
            if (context.getSender().m_9236_().getExistingBlockEntity(this.pos) instanceof NetworkBlockEntity networkBlockEntity) {
               networkBlockEntity.clientboundFieldSync().receiveRequest(this.requests, context.getSender());
            }
         }
      });
      return true;
   }
}
