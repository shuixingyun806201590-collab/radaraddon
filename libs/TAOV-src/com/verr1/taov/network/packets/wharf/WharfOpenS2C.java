package com.verr1.taov.network.packets.wharf;

import com.verr1.taov.blocks.wharf.WharfScreen;
import com.verr1.taov.blocks.wharf.WharfShipEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record WharfOpenS2C(BlockPos pos, List<WharfShipEntry> entries) {
   public static void encode(WharfOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeInt(m.entries.size());

      for (WharfShipEntry entry : m.entries) {
         WharfShipEntry.encode(entry, buf);
      }
   }

   public static WharfOpenS2C decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      int size = buf.readInt();
      List<WharfShipEntry> entries = new ArrayList<>(size);

      for (int i = 0; i < size; i++) {
         entries.add(WharfShipEntry.decode(buf));
      }

      return new WharfOpenS2C(pos, entries);
   }

   public static void handle(WharfOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> WharfOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(WharfOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof WharfScreen screen) {
               screen.refresh(m.entries);
            } else {
               mc.m_91152_(new WharfScreen(m.pos, m.entries));
            }
         }
      }
   }
}
