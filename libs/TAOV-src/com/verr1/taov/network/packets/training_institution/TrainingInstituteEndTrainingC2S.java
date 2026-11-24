package com.verr1.taov.network.packets.training_institution;

import com.verr1.taov.blocks.training_institution.TrainingInstituteBlockEntity;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record TrainingInstituteEndTrainingC2S(BlockPos pos, int crewIndex) {
   public static void encode(TrainingInstituteEndTrainingC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeInt(m.crewIndex);
   }

   public static TrainingInstituteEndTrainingC2S decode(FriendlyByteBuf buf) {
      return new TrainingInstituteEndTrainingC2S(buf.m_130135_(), buf.readInt());
   }

   public static void handle(TrainingInstituteEndTrainingC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof TrainingInstituteBlockEntity tibe) {
               tibe.endTraining(m.crewIndex);
               TaovNetworks.openTrainingInstituteTo(player, tibe);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
