package com.verr1.taov.network.packets;

import com.verr1.taov.items.AirHybridPlannerDebugItem;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

public record AirHybridPlannerDebugLeftClickPacket() {
   public static void encode(AirHybridPlannerDebugLeftClickPacket packet, FriendlyByteBuf buf) {
   }

   public static AirHybridPlannerDebugLeftClickPacket decode(FriendlyByteBuf buf) {
      return new AirHybridPlannerDebugLeftClickPacket();
   }

   public static void handle(AirHybridPlannerDebugLeftClickPacket packet, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ServerPlayer player = context.getSender();
         if (player != null) {
            ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
            if (stack.m_41720_() instanceof AirHybridPlannerDebugItem debugItem) {
               debugItem.handleLeftClickSelection(player, stack);
            }
         }
      });
      context.setPacketHandled(true);
   }
}
