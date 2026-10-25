package com.verr1.controlcraft.foundation.network.packets;

import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent.Context;

public class BlockBoundClientPacket extends BlockBoundPacket {
   private BlockBoundClientPacket(
      BlockPos boundPos, RegisteredPacketType type, List<Double> doubles, List<Long> longs, List<String> utf8s, List<Boolean> booleans
   ) {
      super(boundPos, type, doubles, longs, utf8s, booleans);
   }

   public BlockBoundClientPacket(FriendlyByteBuf buf) {
      super(buf);
   }

   @Override
   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         LocalPlayer player = Minecraft.m_91087_().f_91074_;
         Level world = player.m_9236_();
         if (world != null && world.m_46749_(this.getBoundPos())) {
            if (world.getExistingBlockEntity(this.getBoundPos()) instanceof IPacketHandler handler) {
               handler.handleClient(context, this);
            }
         }
      });
      return true;
   }

   public static class builder {
      private final BlockPos boundPos;
      private final RegisteredPacketType type;
      private List<Double> doubles = new ArrayList<>();
      private List<Long> longs = new ArrayList<>();
      private List<String> utf8s = new ArrayList<>();
      private List<Boolean> booleans = new ArrayList<>();

      public builder(BlockPos pos, RegisteredPacketType type) {
         this.boundPos = pos;
         this.type = type;
      }

      public BlockBoundClientPacket.builder withDouble(double d) {
         this.doubles.add(d);
         return this;
      }

      public BlockBoundClientPacket.builder withLong(long l) {
         this.longs.add(l);
         return this;
      }

      public BlockBoundClientPacket.builder withUtf8(String s) {
         this.utf8s.add(s);
         return this;
      }

      public BlockBoundClientPacket.builder withBoolean(boolean b) {
         this.booleans.add(b);
         return this;
      }

      public BlockBoundClientPacket build() {
         return new BlockBoundClientPacket(this.boundPos, this.type, this.doubles, this.longs, this.utf8s, this.booleans);
      }
   }
}
