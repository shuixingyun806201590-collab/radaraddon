package com.verr1.taov.index;

import com.verr1.taov.TaovMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public class TaovTags {
   public static void register() {
      TaovTags.TaovBlockTags.sectionRegister();
      TaovTags.TaovItemTags.sectionRegister();
   }

   public static class TaovBlockTags {
      public static final TagKey<Block> REPAIR_NBT = makeTag("repair_nbt");
      public static final TagKey<Block> REPAIRABLE_CHEAP = makeTag("repairable_cheap");
      public static final TagKey<Block> REPAIRABLE_EXPENSIVE = makeTag("repairable_expensive");
      public static final TagKey<Block> UNMOVEABLE = makeTag("unmovable");
      public static final TagKey<Block> MONOMATERIAL_COPYCAT = makeTag("monomaterial_copycat");

      public static TagKey<Block> makeTag(String path) {
         return TagKey.m_203882_(getBlockRegistryKey(), TaovMod.asResource(path));
      }

      public static ResourceKey<Registry<Block>> getBlockRegistryKey() {
         return Registries.f_256747_;
      }

      public static void sectionRegister() {
      }
   }

   public static class TaovItemTags {
      public static final TagKey<Item> COPYCAT_REPAIRABLE = makeTag("copycat_repairable");

      public static TagKey<Item> makeTag(String path) {
         return TagKey.m_203882_(getItemRegistryKey(), TaovMod.asResource(path));
      }

      public static ResourceKey<Registry<Item>> getItemRegistryKey() {
         return Registries.f_256913_;
      }

      public static void sectionRegister() {
      }
   }
}
