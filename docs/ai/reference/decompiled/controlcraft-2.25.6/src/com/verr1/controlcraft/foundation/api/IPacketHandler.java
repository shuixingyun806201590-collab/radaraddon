package com.verr1.controlcraft.foundation.api;

import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import net.minecraftforge.network.NetworkEvent.Context;

public interface IPacketHandler {
   default void handleClient(Context context, BlockBoundClientPacket packet) {
   }

   default void handleServer(Context context, BlockBoundServerPacket packet) {
   }
}
