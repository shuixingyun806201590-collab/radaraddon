package com.verr1.taov.network.packets.item_sync;

import com.verr1.taov.network.synchronizer.INetworkItem;
import com.verr1.taov.util.TaovClientUtils;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record ItemSyncToClientPacket(CompoundTag pack) {
   public static void encode(ItemSyncToClientPacket packet, FriendlyByteBuf buf) {
      buf.m_130079_(packet.pack);
   }

   public static ItemSyncToClientPacket decode(FriendlyByteBuf buf) {
      CompoundTag tag = buf.m_130260_();
      return new ItemSyncToClientPacket(tag);
   }

   public static void handle(ItemSyncToClientPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ItemSyncToClientPacket.Client.doSynchronization(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doSynchronization(ItemSyncToClientPacket m) {
         Player p = TaovClientUtils.player();
         if (p != null) {
            ItemStack stack = p.m_21120_(InteractionHand.MAIN_HAND);
            if (stack.m_41720_() instanceof INetworkItem networkItem) {
               networkItem.receiveAtClient(stack, m.pack);
            }
         }
      }
   }
}
