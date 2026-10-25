package com.verr1.taov.network.packets.island;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.island.gui.BattleStatusScreen;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record BattleStatusOpenS2C(TaovBattleData battleData, String name, String secondName) {
   public static void encode(BattleStatusOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(m.battleData.serialize());
      buf.m_130070_(m.name);
      buf.m_130070_(m.secondName);
   }

   public static BattleStatusOpenS2C decode(FriendlyByteBuf buf) {
      CompoundTag battleTag = Objects.requireNonNull(buf.m_130260_(), "battledata nbt is null");
      TaovBattleData battleData = TaovBattleData.deserialize(battleTag);
      return new BattleStatusOpenS2C(battleData, buf.m_130277_(), buf.m_130277_());
   }

   public static void handle(BattleStatusOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BattleStatusOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(BattleStatusOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         LocalPlayer player = mc.f_91074_;
         if (player != null) {
            mc.m_91152_(new BattleStatusScreen(m.battleData, m.name, m.secondName));
         }
      }
   }
}
