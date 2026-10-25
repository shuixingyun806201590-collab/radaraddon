package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.compact.xaero.ClientFleetCache;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record FleetMapAddS2C(FleetRenderEntry entry) {
   public static void encode(FleetMapAddS2C msg, FriendlyByteBuf buf) {
      FleetRenderEntry.encode(msg.entry(), buf);
   }

   public static FleetMapAddS2C decode(FriendlyByteBuf buf) {
      return new FleetMapAddS2C(FleetRenderEntry.decode(buf));
   }

   public static void handle(FleetMapAddS2C msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFleetCache.add(msg.entry())));
      ctx.setPacketHandled(true);
   }
}
