package com.verr1.taov.network.packets.item_sync;

import com.verr1.taov.network.synchronizer.INetworkItem;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

public record ItemSyncToServerPacket(CompoundTag pack) {
   public static void encode(ItemSyncToServerPacket packet, FriendlyByteBuf buf) {
      buf.m_130079_(packet.pack);
   }

   public static ItemSyncToServerPacket decode(FriendlyByteBuf buf) {
      CompoundTag tag = buf.m_130260_();
      return new ItemSyncToServerPacket(tag);
   }

   public static void handle(ItemSyncToServerPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            ItemStack is = player.m_21120_(InteractionHand.MAIN_HAND);
            if (is.m_41720_() instanceof INetworkItem networkItem) {
               networkItem.receiveAtServer(is, player, m.pack);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
