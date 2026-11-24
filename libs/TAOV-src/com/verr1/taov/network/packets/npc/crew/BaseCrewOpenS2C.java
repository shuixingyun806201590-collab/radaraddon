package com.verr1.taov.network.packets.npc.crew;

import com.verr1.taov.entities.npcs.crew.BaseCrewScreen;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record BaseCrewOpenS2C(int entityId, CrewProperties props, float health, float maxHealth) {
   public static void encode(BaseCrewOpenS2C m, FriendlyByteBuf buf) {
      buf.writeInt(m.entityId);
      buf.m_130079_(CrewProperties.SER.serialize(m.props));
      buf.writeFloat(m.health);
      buf.writeFloat(m.maxHealth);
   }

   public static BaseCrewOpenS2C decode(FriendlyByteBuf buf) {
      return new BaseCrewOpenS2C(buf.readInt(), (CrewProperties)CrewProperties.SER.deserialize(buf.m_130260_()), buf.readFloat(), buf.readFloat());
   }

   public static void handle(BaseCrewOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BaseCrewOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(BaseCrewOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof BaseCrewScreen screen && screen.getEntityId() == m.entityId) {
               screen.refresh(m.props, m.health, m.maxHealth);
               return;
            }

            mc.m_91152_(new BaseCrewScreen(m.entityId, m.props, m.health, m.maxHealth));
         }
      }
   }
}
