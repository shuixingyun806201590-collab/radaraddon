package com.verr1.controlcraft.foundation.network.packets;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public abstract class BlockBoundPacket extends SimplePacketBase {
   private final BlockPos boundPos;
   private final RegisteredPacketType type;
   private final int doubleLength;
   private List<Double> doubles = new ArrayList<>();
   private final int longLength;
   private List<Long> longs = new ArrayList<>();
   private final int utf8Length;
   private List<String> utf8s = new ArrayList<>();
   private final int booleanLength;
   private List<Boolean> booleans = new ArrayList<>();

   public BlockPos getBoundPos() {
      return this.boundPos;
   }

   protected BlockBoundPacket(BlockPos boundPos, RegisteredPacketType type, List<Double> doubles, List<Long> longs, List<String> utf8s, List<Boolean> booleans) {
      this.boundPos = boundPos;
      this.type = type;
      this.doubles = doubles;
      this.longs = longs;
      this.utf8s = utf8s;
      this.booleans = booleans;
      this.doubleLength = doubles.size();
      this.longLength = longs.size();
      this.utf8Length = utf8s.size();
      this.booleanLength = booleans.size();
   }

   public BlockBoundPacket(FriendlyByteBuf buf) {
      this.boundPos = buf.m_130135_();
      this.type = (RegisteredPacketType)buf.m_130066_(RegisteredPacketType.class);
      this.doubleLength = buf.readInt();

      for (int i = 0; i < this.doubleLength; i++) {
         this.doubles.add(buf.readDouble());
      }

      this.longLength = buf.readInt();

      for (int i = 0; i < this.longLength; i++) {
         this.longs.add(buf.readLong());
      }

      this.utf8Length = buf.readInt();

      for (int i = 0; i < this.utf8Length; i++) {
         this.utf8s.add(buf.m_130277_());
      }

      this.booleanLength = buf.readInt();

      for (int i = 0; i < this.booleanLength; i++) {
         this.booleans.add(buf.readBoolean());
      }
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.boundPos);
      buffer.m_130068_(this.type);
      buffer.writeInt(this.doubleLength);

      for (Double d : this.doubles) {
         buffer.writeDouble(d);
      }

      buffer.writeInt(this.longLength);

      for (Long l : this.longs) {
         buffer.writeLong(l);
      }

      buffer.writeInt(this.utf8Length);

      for (String s : this.utf8s) {
         buffer.m_130070_(s);
      }

      buffer.writeInt(this.booleanLength);

      for (Boolean b : this.booleans) {
         buffer.writeBoolean(b);
      }
   }

   public abstract boolean handle(Context var1);

   public List<Double> getDoubles() {
      return this.doubles;
   }

   public List<Long> getLongs() {
      return this.longs;
   }

   public List<String> getUtf8s() {
      return this.utf8s;
   }

   public RegisteredPacketType getType() {
      return this.type;
   }

   public List<Boolean> getBooleans() {
      return this.booleans;
   }
}
