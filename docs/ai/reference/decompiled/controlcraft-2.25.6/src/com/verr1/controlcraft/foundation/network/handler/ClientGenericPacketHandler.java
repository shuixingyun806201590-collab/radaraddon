package com.verr1.controlcraft.foundation.network.handler;

import com.verr1.controlcraft.foundation.network.packets.GenericClientPacket;
import net.minecraftforge.network.NetworkEvent.Context;

public class ClientGenericPacketHandler {
   public static void dispatchPacket(GenericClientPacket packet, Context context) {
      switch (packet.getType()) {
      }
   }
}
