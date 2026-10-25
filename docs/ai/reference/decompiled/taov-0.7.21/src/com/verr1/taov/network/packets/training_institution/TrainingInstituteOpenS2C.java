package com.verr1.taov.network.packets.training_institution;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.training_institution.TrainingInstituteScreen;
import com.verr1.taov.blocks.training_institution.TrainingInstituteScreenContext;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record TrainingInstituteOpenS2C(BlockPos pos, List<CrewProperties> crews, int instituteLevel, CrewProfession crewProfession, int maxCrews) {
   public static void encode(TrainingInstituteOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofList(CrewProperties.SER).serialize(m.crews));
      buf.writeInt(m.instituteLevel);
      buf.m_130068_(m.crewProfession);
      buf.writeInt(m.maxCrews);
   }

   public static TrainingInstituteOpenS2C decode(FriendlyByteBuf buf) {
      return new TrainingInstituteOpenS2C(
         buf.m_130135_(),
         (List<CrewProperties>)SerializeUtils.ofList(CrewProperties.SER).deserialize(buf.m_130260_()),
         buf.readInt(),
         (CrewProfession)buf.m_130066_(CrewProfession.class),
         buf.readInt()
      );
   }

   public static void handle(TrainingInstituteOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TrainingInstituteOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(TrainingInstituteOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof TrainingInstituteScreen screen) {
               screen.refresh(m.crews, m.instituteLevel, m.crewProfession);
            } else {
               mc.m_91152_(new TrainingInstituteScreen(new TrainingInstituteScreenContext(m.pos, m.crews, m.instituteLevel, m.crewProfession, m.maxCrews)));
            }
         }
      }
   }
}
