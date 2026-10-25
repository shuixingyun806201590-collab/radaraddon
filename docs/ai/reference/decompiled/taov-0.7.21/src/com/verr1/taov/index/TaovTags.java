package com.verr1.taov.index;

import com.verr1.taov.TaovMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;

public class TaovTags {
   public static void register() {
      TaovTags.TaovBlockTags.sectionRegister();
      TaovTags.TaovItemTags.sectionRegister();
      TaovTags.TaovBiomeTags.sectionRegister();
   }

   public static class TaovBiomeTags {
      public static final TagKey<Biome> IS_COMMON_OCEAN = makeTag("is_common_ocean");
      public static final TagKey<Biome> IS_DEEP_OCEAN = makeTag("is_deep_ocean");

      public static TagKey<Biome> makeTag(String path) {
         return TagKey.m_203882_(getBiomeRegistryKey(), TaovMod.asResource(path));
      }

      public static ResourceKey<Registry<Biome>> getBiomeRegistryKey() {
         return Registries.f_256952_;
      }

      public static void sectionRegister() {
      }
   }

   public static class TaovBlockTags {
      public static final TagKey<Block> REPAIR_NBT = makeTag("repair_nbt");
      public static final TagKey<Block> REPAIRABLE_CHEAP = makeTag("repairable_cheap");
      public static final TagKey<Block> REPAIRABLE_EXPENSIVE = makeTag("repairable_expensive");
      public static final TagKey<Block> UNMOVEABLE = makeTag("unmovable");
      public static final TagKey<Block> MONOMATERIAL_COPYCAT = makeTag("monomaterial_copycat");
      public static final TagKey<Block> SHIP_THREAT_RACK = makeTag("ship_threat/rack");
      public static final TagKey<Block> SHIP_THREAT_CANNON = makeTag("ship_threat/cannon");
      public static final TagKey<Block> SHIP_THREAT_AUTOCANNON = makeTag("ship_threat/autocannon");
      public static final TagKey<Block> SHIP_THREAT_RESOURCE = makeTag("ship_threat/resource");
      public static final TagKey<Block> SHIP_THREAT_WEAKNESS = makeTag("ship_threat/weakness");
      public static final TagKey<Block> COMFORTABLE_FURNITURE = makeTag("comfortable_furniture");
      public static final TagKey<Block> COMFORTABLE_DECO = makeTag("comfortable_deco");
      public static final TagKey<Block> TRASH = makeTag("trash");
      public static final TagKey<Block> LUXURY_FURNITURE = makeTag("luxury_furniture");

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
