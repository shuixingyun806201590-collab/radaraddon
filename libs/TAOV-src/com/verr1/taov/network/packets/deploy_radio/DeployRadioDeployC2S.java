package com.verr1.taov.network.packets.deploy_radio;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.deploy_radio.DeployRadioBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record DeployRadioDeployC2S(BlockPos pos, AIVehicleUnit vehicle, BlockPos pixel) {
   public static void encode(DeployRadioDeployC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(AIVehicleUnit.SER.serialize(m.vehicle));
      buf.m_130064_(m.pixel);
   }

   public static DeployRadioDeployC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      AIVehicleUnit vehicle = (AIVehicleUnit)AIVehicleUnit.SER.deserialize(buf.m_130260_());
      BlockPos pixel = buf.m_130135_();
      return new DeployRadioDeployC2S(pos, vehicle, pixel);
   }

   public static void handle(DeployRadioDeployC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof DeployRadioBlockEntity radio) {
               radio.deployAlly(m.vehicle, m.pixel, player);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
