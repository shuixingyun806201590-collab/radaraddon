package com.verr1.taov.network.packets.island;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.island.gui.IslandStatusScreen;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandStatusOpenS2C(TaovIslandStatsData islandData) {
   public static void encode(IslandStatusOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(m.islandData.serialize());
   }

   public static IslandStatusOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag islandTag = Objects.requireNonNull(buf.m_130260_(), "islandData nbt is null");
      TaovIslandStatsData islandData = TaovIslandStatsData.deserialize(islandTag);
      return new IslandStatusOpenS2C(islandData);
   }

   public static void handle(IslandStatusOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> IslandStatusOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(IslandStatusOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         if (player != null) {
            mc.m_91152_(new IslandStatusScreen(m.islandData));
         }
      }
   }
}
