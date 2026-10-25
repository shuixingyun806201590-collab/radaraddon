package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.compact.xaero.ClientFactionCache;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record FactionMapAddS2C(FactionRenderEntry entry) {
   public static void encode(FactionMapAddS2C msg, FriendlyByteBuf buf) {
      FactionRenderEntry.encode(msg.entry(), buf);
   }

   public static FactionMapAddS2C decode(FriendlyByteBuf buf) {
      return new FactionMapAddS2C(FactionRenderEntry.decode(buf));
   }

   public static void handle(FactionMapAddS2C msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFactionCache.add(msg.entry())));
      ctx.setPacketHandled(true);
   }
}
