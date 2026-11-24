package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.compact.xaero.ClientBattleCache;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record BattleMapAddS2C(BattleRenderEntry entry) {
   public static void encode(BattleMapAddS2C msg, FriendlyByteBuf buf) {
      BattleRenderEntry.encode(msg.entry(), buf);
   }

   public static BattleMapAddS2C decode(FriendlyByteBuf buf) {
      return new BattleMapAddS2C(BattleRenderEntry.decode(buf));
   }

   public static void handle(BattleMapAddS2C msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBattleCache.add(msg.entry())));
      ctx.setPacketHandled(true);
   }
}
