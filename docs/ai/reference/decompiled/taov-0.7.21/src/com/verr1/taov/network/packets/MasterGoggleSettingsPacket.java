package com.verr1.taov.network.packets;

import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record MasterGoggleSettingsPacket(double c, double g, double vt, double vss, double tht, Direction direction, Vector3dc offset, boolean rocket) {
   public static void encode(MasterGoggleSettingsPacket m, FriendlyByteBuf buf) {
      buf.writeDouble(m.c);
      buf.writeDouble(m.g);
      buf.writeDouble(m.vt);
      buf.writeDouble(m.vss);
      buf.writeDouble(m.tht);
      buf.m_130068_(m.direction);
      buf.writeDouble(m.offset.x());
      buf.writeDouble(m.offset.y());
      buf.writeDouble(m.offset.z());
      buf.writeBoolean(m.rocket);
   }

   public static MasterGoggleSettingsPacket decode(FriendlyByteBuf buf) {
      return new MasterGoggleSettingsPacket(
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         (Direction)buf.m_130066_(Direction.class),
         new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble()),
         buf.readBoolean()
      );
   }

   public static void handle(MasterGoggleSettingsPacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ServerPlayer player = context.getSender();
         if (player != null) {
            ItemStack is = player.m_21120_(InteractionHand.MAIN_HAND);
            if (is.m_150930_(TaovWeaponBlocks.MASTER_GOGGLE.m_5456_())) {
               CompoundTag tag = is.m_41784_();
               player.m_150109_().m_6596_();
            }
         }
      });
      context.setPacketHandled(true);
   }
}
