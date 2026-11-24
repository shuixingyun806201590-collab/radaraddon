package com.verr1.taov.network.packets.ship_design_bureau;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ship_design_bureau.ShipDesignBureauBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record ShipDesignBureauOrderC2S(BlockPos pos, long islandKey, long shipdockKey, AIVehicleUnit vehicle) {
   public static void encode(ShipDesignBureauOrderC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.islandKey);
      buf.writeLong(m.shipdockKey);
      buf.m_130079_(AIVehicleUnit.SER.serialize(m.vehicle));
   }

   public static ShipDesignBureauOrderC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      long islandKey = buf.readLong();
      long shipdockKey = buf.readLong();
      AIVehicleUnit vehicle = (AIVehicleUnit)AIVehicleUnit.SER.deserialize(buf.m_130260_());
      return new ShipDesignBureauOrderC2S(pos, islandKey, shipdockKey, vehicle);
   }

   public static void handle(ShipDesignBureauOrderC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof ShipDesignBureauBlockEntity bureau) {
               bureau.setShipOrder(m.islandKey, m.shipdockKey, m.vehicle, bureau.getIsMetropolitan(player), player);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
