package com.verr1.taov.network.packets.safe_harbor;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.safe_harbor.SafeHarborScreen;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record SafeHarborOpenS2C(BlockPos pos, TaovSafeSpotData data, List<TaovMissionUnit> missions) {
   public static void encode(SafeHarborOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(m.data.serialize());
      buf.m_130079_(SerializeUtils.ofList(TaovMissionUnit.SER).serialize(m.missions));
   }

   public static SafeHarborOpenS2C decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      CompoundTag dataTag = buf.m_130260_();
      TaovSafeSpotData data = dataTag != null && !dataTag.m_128456_() ? TaovSafeSpotData.deserialize(dataTag) : TaovSafeSpotData.getDefault();
      List<TaovMissionUnit> missions = (List<TaovMissionUnit>)SerializeUtils.ofList(TaovMissionUnit.SER).deserialize(buf.m_130260_());
      return new SafeHarborOpenS2C(pos, data, missions);
   }

   public static void handle(SafeHarborOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SafeHarborOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(SafeHarborOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof SafeHarborScreen screen) {
               screen.refresh(m.missions);
            } else {
               mc.m_91152_(new SafeHarborScreen(m.pos, m.data, m.missions));
            }
         }
      }
   }
}
