package com.verr1.controlcraft.foundation.data;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

public class NetworkKey implements StringRepresentable {
   private static final Map<String, NetworkKey> registry = new HashMap<>();
   private final String key;
   private int permissionLevel = 0;

   private NetworkKey(String key) {
      this.key = key;
   }

   private NetworkKey(String key, int permissionLevel) {
      this.key = key;
      this.permissionLevel = permissionLevel;
   }

   public static NetworkKey create(String key) {
      return registry.computeIfAbsent(key, k -> new NetworkKey(key));
   }

   public static NetworkKey create(String key, int permissionLevel) {
      return registry.computeIfAbsent(key, k -> new NetworkKey(key, permissionLevel));
   }

   public CompoundTag serialize() {
      CompoundTag t = new CompoundTag();
      t.m_128359_("key", this.key);
      return t;
   }

   public int permissionLevel() {
      return this.permissionLevel;
   }

   public void setPermissionLevel(int permissionLevel) {
      this.permissionLevel = permissionLevel;
   }

   @Override
   public boolean equals(Object obj) {
      return obj instanceof NetworkKey key_ ? this.key.equals(key_.key) : false;
   }

   @Override
   public int hashCode() {
      return this.key.hashCode();
   }

   public static NetworkKey deserialize(CompoundTag t) {
      return new NetworkKey(t.m_128461_("key"));
   }

   @NotNull
   public String m_7912_() {
      return this.key;
   }
}
