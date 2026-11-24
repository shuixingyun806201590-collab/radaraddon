package com.verr1.taov.unstable.data.schematic;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;

public class SchematicKey {
   public static final SchematicKey EMPTY = new SchematicKey("empty", "empty");
   final String namespace;
   final String name;

   public SchematicKey(String namespace, String name) {
      this.namespace = namespace;
      this.name = name;
   }

   public String getFullName() {
      return this.namespace + "-" + this.name;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create().withString("namespace", this.namespace).withString("name", this.name).build();
   }

   public static SchematicKey deserialize(CompoundTag tag) {
      String namespace = tag.m_128461_("namespace");
      String name = tag.m_128461_("name");
      return new SchematicKey(namespace, name);
   }

   @Override
   public boolean equals(Object object) {
      if (this == object) {
         return true;
      } else {
         return !(object instanceof SchematicKey that) ? false : Objects.equals(this.namespace, that.namespace) && Objects.equals(this.name, that.name);
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.namespace, this.name);
   }
}
