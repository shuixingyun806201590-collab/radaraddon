package com.verr1.taov.network.packets.island;

import com.verr1.taov.foundation.data.islands.TaovFactionData;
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

public record IslandStatusOpenS2C(TaovIslandStatsData islandData, TaovFactionData factionData, String teamKey, int relationSupport) {
   public static void encode(IslandStatusOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(m.islandData.serialize());
      buf.m_130079_(m.factionData.serialize());
      buf.m_130070_(m.teamKey);
      buf.writeInt(m.relationSupport);
   }

   public static IslandStatusOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag islandTag = Objects.requireNonNull(buf.m_130260_(), "islandData nbt is null");
      TaovIslandStatsData islandData = TaovIslandStatsData.deserialize(islandTag);
      CompoundTag factionTag = Objects.requireNonNull(buf.m_130260_(), "factionData nbt is null");
      TaovFactionData factionData = TaovFactionData.deserialize(factionTag);
      String teamKey = buf.m_130277_();
      int relationSupport = buf.readInt();
      return new IslandStatusOpenS2C(islandData, factionData, teamKey, relationSupport);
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
            mc.m_91152_(new IslandStatusScreen(m.islandData, m.factionData, m.teamKey, m.relationSupport));
         }
      }
   }
}
