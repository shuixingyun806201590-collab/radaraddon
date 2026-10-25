package com.verr1.controlcraft.content.links.integration;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

public class WrappedChannel {
   private static final Serializer<List<IoData>> SERIALIZER = SerializeUtils.ofList(SerializeUtils.of(IoData::serialize, IoData::deserialize));
   public final BlockPos pos;
   public final List<IoData> ioDatas = new ArrayList<>();
   private final CompoundTag inventoryTag = new CompoundTag();

   public void overrideData(List<WirelessIO> ios) {
      this.ioDatas.clear();
      ios.forEach(io -> this.ioDatas.add(new IoData((Double)io.minMax.get(true), (Double)io.minMax.get(false), io.ioName, io.enabled, io.isInput)));
   }

   public int size() {
      return this.ioDatas.size();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130079_(SERIALIZER.serialize(this.ioDatas));
      buffer.m_130064_(this.pos);
   }

   public CompoundTag inventoryTag() {
      return this.inventoryTag;
   }

   public WrappedChannel(FriendlyByteBuf buf) {
      this.ioDatas.addAll(SERIALIZER.deserialize(buf.m_130260_()));
      this.pos = buf.m_130135_();
   }

   public WrappedChannel(BlockPos pos) {
      this.pos = pos;
   }

   public void serialize(CompoundTag invNbt) {
      this.inventoryTag.m_128365_("items", invNbt);
   }

   public CompoundTag saveToTag() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("inv", this.inventoryTag.m_128469_("items"));
      return tag;
   }

   public void loadFromTag(CompoundTag tag) {
      this.serialize(tag.m_128469_("inv"));
   }
}
