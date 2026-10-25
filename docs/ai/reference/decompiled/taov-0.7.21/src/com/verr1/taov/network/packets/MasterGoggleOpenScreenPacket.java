package com.verr1.taov.network.packets;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.foundation.ui.screens.MasterGoggleScreen;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record MasterGoggleOpenScreenPacket(double c, double g, double vt, double vss, double tht, Direction direction, Vector3dc offset, boolean rocket) {
   public static void encode(MasterGoggleOpenScreenPacket m, FriendlyByteBuf buf) {
      buf.writeDouble(m.c);
      buf.writeDouble(m.g);
      buf.writeDouble(m.vt);
      buf.writeDouble(m.vss);
      buf.writeDouble(m.tht);
      buf.m_130068_(m.direction);
      buf.writeDouble(m.offset.x());
      buf.writeDouble(m.offset.y());
      buf.writeDouble(m.offset.z());
      buf.writeBoolean(m.rocket);
   }

   public static MasterGoggleOpenScreenPacket decode(FriendlyByteBuf buf) {
      return new MasterGoggleOpenScreenPacket(
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         (Direction)buf.m_130066_(Direction.class),
         new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble()),
         buf.readBoolean()
      );
   }

   public static void handle(MasterGoggleOpenScreenPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> MasterGoggleOpenScreenPacket.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(MasterGoggleOpenScreenPacket m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            ScreenOpener.open(new MasterGoggleScreen(m.c(), m.g(), m.vt(), m.vss(), m.tht(), m.rocket(), m.direction(), m.offset()));
         }
      }
   }
}
