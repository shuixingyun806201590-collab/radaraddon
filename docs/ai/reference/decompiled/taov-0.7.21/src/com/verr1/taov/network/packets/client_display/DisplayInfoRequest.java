package com.verr1.taov.network.packets.client_display;

import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent.Context;

public record DisplayInfoRequest(BlockPos pos) {
   public static void encode(DisplayInfoRequest m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
   }

   public static DisplayInfoRequest decode(FriendlyByteBuf buf) {
      return new DisplayInfoRequest(buf.m_130135_());
   }

   public static void handle(DisplayInfoRequest m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sender = c.getSender();
         if (sender != null) {
            ServerLevel level = sender.m_284548_();
            BlockEntity be = (BlockEntity)BlockEntityGetter.getLevelBlockEntityAt(level, m.pos, BlockEntity.class).orElse(null);
            if (be != null) {
               float progress = NetInfoGetter.autoGet(be);
               float progress2 = NetInfoGetter.autoGetSecond(be);
               DisplayInfoSync p = new DisplayInfoSync(m.pos, progress, progress2);
               TaovNetworks.sendToPlayer(p, sender);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
