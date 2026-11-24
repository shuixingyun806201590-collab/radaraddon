package com.verr1.taov.network.packets.team;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.teams.team_foundation_block.TeamFoundationInfoTransfer;
import com.verr1.taov.blocks.teams.team_foundation_block.TeamFoundationScreen;
import com.verr1.taov.util.TaovSerializers;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record TeamFoundationOpenS2C(
   List<String> teammates, String team, Component teamDisplay, Map<String, Vec3> playerPos, BlockPos pos, TeamFoundationInfoTransfer info
) {
   public static void encode(TeamFoundationOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(SerializeUtils.ofList(SerializeUtils.STRING).serialize(m.teammates));
      buf.m_130070_(m.team);
      buf.m_130083_(m.teamDisplay);
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.STRING, TaovSerializers.VEC3).serialize(m.playerPos));
      buf.m_130064_(m.pos);
      buf.m_130079_(TeamFoundationInfoTransfer.SER.serialize(m.info));
   }

   public static TeamFoundationOpenS2C decode(FriendlyByteBuf buf) {
      return new TeamFoundationOpenS2C(
         (List<String>)SerializeUtils.ofList(SerializeUtils.STRING).deserialize(buf.m_130260_()),
         buf.m_130277_(),
         buf.m_130238_(),
         (Map<String, Vec3>)SerializeUtils.ofMap(SerializeUtils.STRING, TaovSerializers.VEC3).deserialize(buf.m_130260_()),
         buf.m_130135_(),
         (TeamFoundationInfoTransfer)TeamFoundationInfoTransfer.SER.deserialize(buf.m_130260_())
      );
   }

   public static void handle(TeamFoundationOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TeamFoundationOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(TeamFoundationOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            mc.m_91152_(new TeamFoundationScreen(m.teammates, m.team, m.teamDisplay, m.playerPos, m.info));
         }
      }
   }
}
