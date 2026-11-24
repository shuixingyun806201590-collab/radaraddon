package com.verr1.taov.network.packets.ship_design_bureau;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ship_design_bureau.ShipDesignBureauScreen;
import com.verr1.taov.blocks.ship_design_bureau.ShipDesignBureauTransfer;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record ShipDesignBureauOpenS2C(
   BlockPos pos, List<AIVehicleUnit> vehicles, Map<Long, ShipDesignBureauTransfer> shipdocks, boolean isMetropolitan, FactionPreference preference
) {
   public static void encode(ShipDesignBureauOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofList(AIVehicleUnit.SER).serialize(m.vehicles));
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.LONG, ShipDesignBureauTransfer.SER).serialize(m.shipdocks));
      buf.writeBoolean(m.isMetropolitan);
      buf.m_130079_(SerializeUtils.ofEnum(FactionPreference.class).serialize(m.preference));
   }

   public static ShipDesignBureauOpenS2C decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      List<AIVehicleUnit> vehicles = (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(buf.m_130260_());
      Map<Long, ShipDesignBureauTransfer> shipdocks = (Map<Long, ShipDesignBureauTransfer>)SerializeUtils.ofMap(
            SerializeUtils.LONG, ShipDesignBureauTransfer.SER
         )
         .deserialize(buf.m_130260_());
      boolean isMetropolitan = buf.readBoolean();
      FactionPreference preference = (FactionPreference)SerializeUtils.ofEnum(FactionPreference.class).deserialize(buf.m_130260_());
      return new ShipDesignBureauOpenS2C(pos, vehicles, shipdocks, isMetropolitan, preference);
   }

   public static void handle(ShipDesignBureauOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ShipDesignBureauOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(ShipDesignBureauOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            mc.m_91152_(new ShipDesignBureauScreen(m.pos, m.vehicles, m.shipdocks, m.isMetropolitan, m.preference));
         }
      }
   }
}
