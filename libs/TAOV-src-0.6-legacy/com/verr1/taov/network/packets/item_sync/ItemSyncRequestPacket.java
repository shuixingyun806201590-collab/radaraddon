package com.verr1.taov.network.packets.item_sync;

import com.verr1.taov.network.synchronizer.INetworkItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

public record ItemSyncRequestPacket(List<String> keys) {
   public static void encode(ItemSyncRequestPacket m, FriendlyByteBuf buf) {
      buf.m_130130_(m.keys.size());

      for (String key : m.keys) {
         buf.m_130070_(key);
      }
   }

   public static ItemSyncRequestPacket decode(FriendlyByteBuf buf) {
      int len = buf.m_130242_();
      List<String> keys = new ArrayList<>();

      for (int i = 0; i < len; i++) {
         keys.add(buf.m_130277_());
      }

      return new ItemSyncRequestPacket(keys);
   }

   public static void handle(ItemSyncRequestPacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ServerPlayer player = context.getSender();
         if (player != null) {
            ItemStack is = player.m_21120_(InteractionHand.MAIN_HAND);
            if (is.m_41720_() instanceof INetworkItem networkItem) {
               networkItem.receiveRequest(is, player, m.keys());
            }
         }
      });
      ctx.get().setPacketHandled(true);
   }
}
