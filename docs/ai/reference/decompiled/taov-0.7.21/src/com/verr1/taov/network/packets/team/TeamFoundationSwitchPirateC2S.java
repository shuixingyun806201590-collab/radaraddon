package com.verr1.taov.network.packets.team;

import com.verr1.taov.util.TaovTeamUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record TeamFoundationSwitchPirateC2S() {
   public static void encode(TeamFoundationSwitchPirateC2S m, FriendlyByteBuf buf) {
   }

   public static TeamFoundationSwitchPirateC2S decode(FriendlyByteBuf buf) {
      return new TeamFoundationSwitchPirateC2S();
   }

   public static void handle(TeamFoundationSwitchPirateC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            TaovTeamUtils.switchPirateReduction(sp, sp.m_284548_());
         }
      });
      c.setPacketHandled(true);
   }
}
