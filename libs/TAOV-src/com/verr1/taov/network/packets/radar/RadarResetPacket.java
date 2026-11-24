package com.verr1.taov.network.packets.radar;

import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.hud.ClientRadar;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record RadarResetPacket(long track, Vector3dc position, BlockPos antennaPosition, double mainPedalWidth, double maxDistance) {
   public static final RadarResetPacket DETRACK = new RadarResetPacket(-1L, new Vector3d(), BlockPos.f_121853_, 0.0, 0.0);

   public static void encode(RadarResetPacket m, FriendlyByteBuf buf) {
      buf.writeLong(m.track);
      buf.writeDouble(m.position.x());
      buf.writeDouble(m.position.y());
      buf.writeDouble(m.position.z());
      buf.m_130064_(m.antennaPosition);
      buf.writeDouble(m.mainPedalWidth);
      buf.writeDouble(m.maxDistance);
   }

   public static RadarResetPacket decode(FriendlyByteBuf buf) {
      return new RadarResetPacket(
         buf.readLong(), new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.m_130135_(), buf.readDouble(), buf.readDouble()
      );
   }

   public static void handle(RadarResetPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ClientRadar radar = TaovClient.RADAR_VIEW.radar();
         radar.setTrackedId(m.track);
         radar.setSelfPositionShip(m.position);
         radar.setMainPedalWidth(m.mainPedalWidth);
         radar.setAntennaPosition(m.antennaPosition);
         radar.setMaxDistance(m.maxDistance);
      });
      c.setPacketHandled(true);
   }
}
