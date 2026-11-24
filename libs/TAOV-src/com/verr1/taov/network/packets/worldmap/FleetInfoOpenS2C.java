package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.ui.screens.FleetInfoScreen;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record FleetInfoOpenS2C(TaovFleetData fleet, String factionName1, String factionName2) {
   public static void encode(FleetInfoOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(m.fleet.serialize());
      buf.m_130070_(m.factionName1);
      buf.m_130070_(m.factionName2);
   }

   public static FleetInfoOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag fleetTag = Objects.requireNonNull(buf.m_130260_(), "fleet nbt is null");
      TaovFleetData fleet = TaovFleetData.deserialize(fleetTag);
      String factionName1 = buf.m_130277_();
      String factionName2 = buf.m_130277_();
      return new FleetInfoOpenS2C(fleet, factionName1, factionName2);
   }

   public static void handle(FleetInfoOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> FleetInfoOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(FleetInfoOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91074_ != null) {
            mc.m_91152_(new FleetInfoScreen(m.fleet, m.factionName1, m.factionName2));
         }
      }
   }
}
