package com.verr1.taov.network.packets.economy_daily;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.island.gui.IslandLocationRecord;
import com.verr1.taov.foundation.island.gui.IslandLocationScreen;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandLocationOpenS2C(List<IslandLocationRecord> records) {
   public static void encode(IslandLocationOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(SerializeUtils.ofList(IslandLocationRecord.SER).serialize(m.records));
   }

   public static IslandLocationOpenS2C decode(FriendlyByteBuf buf) {
      List<IslandLocationRecord> record = (List<IslandLocationRecord>)SerializeUtils.ofList(IslandLocationRecord.SER).deserialize(buf.m_130260_());
      return new IslandLocationOpenS2C(record);
   }

   public static void handle(IslandLocationOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> IslandLocationOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(IslandLocationOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         if (player != null) {
            mc.m_91152_(new IslandLocationScreen(m.records));
         }
      }
   }
}
