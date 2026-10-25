package com.verr1.taov.network.packets.deploy_radio;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.deploy_radio.DeployRadioScreen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

public record DeployRadioOpenS2C(BlockPos pos, BlockPos worldCenter, List<BlockPos> enemies, List<AIVehicleUnit> vehicles, Map<String, Integer> counts) {
   public static void encode(DeployRadioOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130064_(m.worldCenter);
      buf.writeInt(m.enemies.size());

      for (BlockPos enemy : m.enemies) {
         buf.m_130064_(enemy);
      }

      buf.m_130079_(SerializeUtils.ofList(AIVehicleUnit.SER).serialize(m.vehicles));
      buf.writeInt(m.counts.size());
      m.counts.forEach((key, count) -> {
         buf.m_130070_(key);
         buf.writeInt(count);
      });
   }

   public static DeployRadioOpenS2C decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      BlockPos worldCenter = buf.m_130135_();
      int enemyCount = buf.readInt();
      List<BlockPos> enemies = new ArrayList<>();

      for (int i = 0; i < enemyCount; i++) {
         enemies.add(buf.m_130135_());
      }

      List<AIVehicleUnit> vehicles = (List<AIVehicleUnit>)SerializeUtils.ofList(AIVehicleUnit.SER).deserialize(buf.m_130260_());
      int countSize = buf.readInt();
      Map<String, Integer> counts = new LinkedHashMap<>();

      for (int i = 0; i < countSize; i++) {
         counts.put(buf.m_130277_(), buf.readInt());
      }

      return new DeployRadioOpenS2C(pos, worldCenter, enemies, vehicles, counts);
   }

   public static void handle(DeployRadioOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> DeployRadioOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(DeployRadioOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            mc.m_91152_(new DeployRadioScreen(m.pos, m.worldCenter, m.enemies, m.vehicles, m.counts));
         }
      }
   }
}
