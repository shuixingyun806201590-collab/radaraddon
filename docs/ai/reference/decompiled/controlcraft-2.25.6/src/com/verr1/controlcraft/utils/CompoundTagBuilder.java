package com.verr1.controlcraft.utils;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

public class CompoundTagBuilder {
   private final CompoundTag toBuild = new CompoundTag();

   public static CompoundTagBuilder create() {
      return new CompoundTagBuilder();
   }

   public CompoundTagBuilder withString(String name, String content) {
      this.toBuild.m_128359_(name, content);
      return this;
   }

   public CompoundTagBuilder withLong(String name, Long content) {
      this.toBuild.m_128356_(name, content);
      return this;
   }

   public CompoundTagBuilder withCompound(String name, CompoundTag content) {
      this.toBuild.m_128365_(name, content);
      return this;
   }

   public CompoundTagBuilder withByteArray(String name, byte[] content) {
      this.toBuild.m_128382_(name, content);
      return this;
   }

   public CompoundTagBuilder withListTag(String name, ListTag content) {
      this.toBuild.m_128365_(name, content);
      return this;
   }

   public CompoundTagBuilder withUUID(String name, UUID uuid) {
      this.toBuild.m_128362_(name, uuid);
      return this;
   }

   public CompoundTag build() {
      return this.toBuild;
   }
}
