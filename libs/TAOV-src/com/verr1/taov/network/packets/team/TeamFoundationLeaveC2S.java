package com.verr1.taov.network.packets.team;

import com.verr1.taov.util.TaovTeamUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent.Context;

public record TeamFoundationLeaveC2S() {
   public static void encode(TeamFoundationLeaveC2S m, FriendlyByteBuf buf) {
   }

   public static TeamFoundationLeaveC2S decode(FriendlyByteBuf buf) {
      return new TeamFoundationLeaveC2S();
   }

   public static void handle(TeamFoundationLeaveC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            Level level = sp.m_9236_();
            if (!level.m_5776_()) {
               TaovTeamUtils.leaveTeamInPage(sp, 250);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
