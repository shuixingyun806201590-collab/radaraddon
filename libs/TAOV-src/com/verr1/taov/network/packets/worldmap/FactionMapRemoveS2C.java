package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.compact.xaero.ClientFactionCache;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record FactionMapRemoveS2C(long factionId) {
   public static void encode(FactionMapRemoveS2C msg, FriendlyByteBuf buf) {
      buf.writeLong(msg.factionId());
   }

   public static FactionMapRemoveS2C decode(FriendlyByteBuf buf) {
      return new FactionMapRemoveS2C(buf.readLong());
   }

   public static void handle(FactionMapRemoveS2C msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFactionCache.remove(msg.factionId())));
      ctx.setPacketHandled(true);
   }
}
