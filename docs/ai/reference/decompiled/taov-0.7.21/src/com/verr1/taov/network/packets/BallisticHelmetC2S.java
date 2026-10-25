package com.verr1.taov.network.packets;

import com.verr1.taov.items.ballistic_displayer.BallisticHelmetItem;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

public record BallisticHelmetC2S(double v0, double drag, double gravity) {
   public static void encode(BallisticHelmetC2S packet, FriendlyByteBuf buf) {
      buf.writeDouble(packet.v0);
      buf.writeDouble(packet.drag);
      buf.writeDouble(packet.gravity);
   }

   public static BallisticHelmetC2S decode(FriendlyByteBuf buf) {
      return new BallisticHelmetC2S(buf.readDouble(), buf.readDouble(), buf.readDouble());
   }

   public static void handle(BallisticHelmetC2S packet, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            for (InteractionHand hand : InteractionHand.values()) {
               ItemStack stack = player.m_21120_(hand);
               if (stack.m_41720_() instanceof BallisticHelmetItem) {
                  applyTo(stack, packet);
                  return;
               }
            }

            ItemStack head = (ItemStack)player.m_150109_().f_35975_.get(3);
            if (head.m_41720_() instanceof BallisticHelmetItem) {
               applyTo(head, packet);
            }
         }
      });
      c.setPacketHandled(true);
   }

   private static void applyTo(ItemStack stack, BallisticHelmetC2S packet) {
      CompoundTag tag = stack.m_41784_();
      CompoundTag root = new CompoundTag();
      root.m_128347_("v0", packet.v0);
      root.m_128347_("drag", packet.drag);
      root.m_128347_("gravity", packet.gravity);
      tag.m_128365_("Ballistics", root);
   }
}
