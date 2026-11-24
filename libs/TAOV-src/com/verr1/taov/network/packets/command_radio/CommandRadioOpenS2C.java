package com.verr1.taov.network.packets.command_radio;

import com.verr1.taov.blocks.command_radio.AllyCommandEntry;
import com.verr1.taov.blocks.command_radio.CommandRadioScreen;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record CommandRadioOpenS2C(BlockPos pos, BlockPos worldCenter, Map<Long, BlockPos> enemies, Map<Long, AllyCommandEntry> allies) {
   public static void encode(CommandRadioOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130064_(m.worldCenter);
      writeEnemyMap(buf, m.enemies);
      writeAllyMap(buf, m.allies);
   }

   public static CommandRadioOpenS2C decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      BlockPos worldCenter = buf.m_130135_();
      Map<Long, BlockPos> enemies = readEnemyMap(buf);
      Map<Long, AllyCommandEntry> allies = readAllyMap(buf);
      return new CommandRadioOpenS2C(pos, worldCenter, enemies, allies);
   }

   public static void handle(CommandRadioOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> CommandRadioOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   private static void writeEnemyMap(FriendlyByteBuf buf, Map<Long, BlockPos> map) {
      buf.writeInt(map.size());
      map.forEach((id, pixel) -> {
         buf.writeLong(id);
         buf.m_130064_(pixel);
      });
   }

   private static Map<Long, BlockPos> readEnemyMap(FriendlyByteBuf buf) {
      int size = buf.readInt();
      Map<Long, BlockPos> map = new LinkedHashMap<>();

      for (int i = 0; i < size; i++) {
         map.put(buf.readLong(), buf.m_130135_());
      }

      return map;
   }

   private static void writeAllyMap(FriendlyByteBuf buf, Map<Long, AllyCommandEntry> map) {
      buf.writeInt(map.size());
      map.forEach((id, entry) -> {
         buf.writeLong(id);
         AllyCommandEntry.encode(entry, buf);
      });
   }

   private static Map<Long, AllyCommandEntry> readAllyMap(FriendlyByteBuf buf) {
      int size = buf.readInt();
      Map<Long, AllyCommandEntry> map = new LinkedHashMap<>();

      for (int i = 0; i < size; i++) {
         map.put(buf.readLong(), AllyCommandEntry.decode(buf));
      }

      return map;
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(CommandRadioOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            mc.m_91152_(new CommandRadioScreen(m.pos, m.worldCenter, m.enemies, m.allies));
         }
      }
   }
}
