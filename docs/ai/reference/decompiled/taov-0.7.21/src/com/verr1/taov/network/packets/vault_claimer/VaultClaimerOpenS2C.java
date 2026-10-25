package com.verr1.taov.network.packets.vault_claimer;

import com.verr1.taov.blocks.vault_claimer.VaultClaimerScreen;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record VaultClaimerOpenS2C(TaovTeamVaultData teamVaultData, String team, boolean hasChest, BlockPos claimerPos) {
   public static void encode(VaultClaimerOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130079_(TaovTeamVaultData.SER.serialize(m.teamVaultData));
      buf.m_130070_(m.team);
      buf.writeBoolean(m.hasChest);
      buf.m_130064_(m.claimerPos);
   }

   public static VaultClaimerOpenS2C decode(FriendlyByteBuf buf) {
      return new VaultClaimerOpenS2C((TaovTeamVaultData)TaovTeamVaultData.SER.deserialize(buf.m_130260_()), buf.m_130277_(), buf.readBoolean(), buf.m_130135_());
   }

   public static void handle(VaultClaimerOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> VaultClaimerOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(VaultClaimerOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            mc.m_91152_(new VaultClaimerScreen(m.teamVaultData, m.team, m.hasChest, m.claimerPos));
         }
      }
   }
}
