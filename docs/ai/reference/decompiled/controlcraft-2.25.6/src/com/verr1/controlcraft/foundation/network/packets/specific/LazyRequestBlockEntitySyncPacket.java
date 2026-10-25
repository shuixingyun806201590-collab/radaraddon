package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public class LazyRequestBlockEntitySyncPacket extends SimplePacketBase {
   private final boolean simplex;
   private final BlockPos pos;
   private final ArrayList<NetworkKey> requests = new ArrayList<>();

   public LazyRequestBlockEntitySyncPacket(boolean simplex, BlockPos pos, List<NetworkKey> requests) {
      this.simplex = simplex;
      this.pos = pos;
      this.requests.addAll(requests);
   }

   public LazyRequestBlockEntitySyncPacket(FriendlyByteBuf buf) {
      this.simplex = buf.readBoolean();
      this.pos = buf.m_130135_();
      int size = buf.readInt();

      for (int i = 0; i < size; i++) {
         this.requests.add(NetworkKey.create(buf.m_130277_()));
      }
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.writeBoolean(this.simplex);
      buffer.m_130064_(this.pos);
      buffer.writeInt(this.requests.size());

      for (NetworkKey request : this.requests) {
         buffer.m_130070_(request.m_7912_());
      }
   }

   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         if (context.getSender().m_9236_().getExistingBlockEntity(this.pos) instanceof INetworkHandle obe) {
            obe.handler().receiveRequest(this.simplex, this.requests, context.getSender());
         }
      });
      return true;
   }
}
