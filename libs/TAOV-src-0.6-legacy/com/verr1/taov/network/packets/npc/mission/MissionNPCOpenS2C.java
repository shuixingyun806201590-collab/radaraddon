package com.verr1.taov.network.packets.npc.mission;

import com.verr1.taov.entities.npcs.mission_npc.MissionNPCScreen;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record MissionNPCOpenS2C(int entityId, List<TaovMissionUnit> missions) {
   public static void encode(MissionNPCOpenS2C m, FriendlyByteBuf buf) {
      buf.writeInt(m.entityId);
      buf.m_236828_(m.missions, (b, o) -> b.m_130079_(TaovMissionUnit.SER.serialize(o)));
   }

   public static MissionNPCOpenS2C decode(FriendlyByteBuf buf) {
      return new MissionNPCOpenS2C(buf.readInt(), buf.m_236845_(b -> (TaovMissionUnit)TaovMissionUnit.SER.deserialize(Objects.requireNonNull(b.m_130260_()))));
   }

   public static void handle(MissionNPCOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> MissionNPCOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(MissionNPCOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            mc.m_91152_(new MissionNPCScreen(m.entityId, m.missions));
         }
      }
   }
}
