package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.compact.xaero.ClientBattleCache;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record BattleMapRemoveS2C(long key) {
   public static void encode(BattleMapRemoveS2C msg, FriendlyByteBuf buf) {
      buf.writeLong(msg.key());
   }

   public static BattleMapRemoveS2C decode(FriendlyByteBuf buf) {
      return new BattleMapRemoveS2C(buf.readLong());
   }

   public static void handle(BattleMapRemoveS2C msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBattleCache.remove(msg.key())));
      ctx.setPacketHandled(true);
   }
}
