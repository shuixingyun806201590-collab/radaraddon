package com.verr1.taov.network.packets.economy_daily;

import com.verr1.taov.util.TaovMissionUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent.Context;

public record EconomyDailyTrashMissionC2S(int index) {
   public static void encode(EconomyDailyTrashMissionC2S m, FriendlyByteBuf buf) {
      buf.writeInt(m.index);
   }

   public static EconomyDailyTrashMissionC2S decode(FriendlyByteBuf buf) {
      return new EconomyDailyTrashMissionC2S(buf.readInt());
   }

   public static void handle(EconomyDailyTrashMissionC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            Level level = sp.m_9236_();
            if (!level.m_5776_()) {
               ServerLevel sLevel = (ServerLevel)level;
               TaovMissionUtils.trashMission(m.index, sLevel, TaovTeamUtils.getPlayerDataKey(sp));
            }
         }
      });
      c.setPacketHandled(true);
   }
}
