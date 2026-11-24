package com.verr1.taov.foundation.ship_summarizer;

import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedDualCannonContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedProjectileRackContraption;
import com.cainiao1053.cbcmoreshells.cannon_control.contraption.MountedTorpedoTubeContraption;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.DualCannonBlock;
import com.cainiao1053.cbcmoreshells.cannons.projectile_rack.ProjectileRackBlock;
import com.cainiao1053.cbcmoreshells.cannons.torpedo_tube.TorpedoTubeBlock;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.simibubi.create.content.contraptions.Contraption;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;

public final class ShipSummarizer {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

   public static Path summarize(ServerLevel level, ServerShip ship) throws IOException {
      String fullName = resolveShipName(ship);
      JsonObject materials = new JsonObject();
      Map<String, List<JsonObject>> collected = new LinkedHashMap<>();

      for (BlockEntity be : collectBlockEntities(level, ship)) {
         CompoundTag tag = be.m_187480_();
         String id = tag.m_128461_("id");

         for (ShipSummaryPreset.Collector collector : ShipSummaryPreset.COLLECTORS) {
            if (collector.matchBlockEntityId().equals(id)) {
               JsonObject record = new JsonObject();

               for (ShipSummaryPreset.FieldSpec field : collector.fields()) {
                  record.add(field.outName(), NbtPathResolver.toJson(NbtPathResolver.resolve(tag, field.path())));
               }

               if (collector.attachCannons() && be instanceof CannonControllerBlockEntity controller) {
                  record.add("cannons", collectCannons(controller, materials));
               }

               collected.computeIfAbsent(collector.section(), k -> new ArrayList<>()).add(record);
            }
         }
      }

      JsonObject equipment = new JsonObject();

      for (ShipSummaryPreset.Collector collectorx : ShipSummaryPreset.COLLECTORS) {
         List<JsonObject> records = collected.get(collectorx.section());
         if (records != null && !records.isEmpty()) {
            equipment.add(collectorx.section(), merge(records, collectorx));
         }
      }

      JsonObject root = new JsonObject();
      root.addProperty("ship_name", fullName);
      root.addProperty("ship_id", ship.getId());
      root.add("equipment", equipment);
      root.add("material_properties", materials);
      Path dir = level.m_7654_().m_6237_().toPath().resolve("ship_summary");
      Files.createDirectories(dir);
      Path out = dir.resolve(sanitizeFileName(fullName) + ".json");
      Files.writeString(out, GSON.toJson(root), StandardCharsets.UTF_8);
      TaovMod.LOGGER.info("Exported ship summary of {} ({} sections) to {}", new Object[]{fullName, equipment.size(), out});
      return out;
   }

   private static String resolveShipName(ServerShip ship) {
      AIBlockNetwork network = AIBlockNetwork.get(ship);
      if (network != null) {
         AIVehicleBlackboard data = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (data != null && data.namespace != null && !data.namespace.isEmpty() && data.name != null) {
            return data.name;
         }
      }

      return AIServer.MANAGER.getDataOf(ship.getId()).map(datax -> datax.storageSchematic.getFullName()).orElse("unknown-ship_" + ship.getId());
   }

   private static List<BlockEntity> collectBlockEntities(ServerLevel level, ServerShip ship) {
      List<BlockEntity> out = new ArrayList<>();
      AABBic aabb = ship.getShipAABB();
      if (aabb == null) {
         return out;
      } else {
         int minCX = aabb.minX() >> 4;
         int maxCX = aabb.maxX() >> 4;
         int minCZ = aabb.minZ() >> 4;
         int maxCZ = aabb.maxZ() >> 4;

         for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
               LevelChunk chunk = level.m_6325_(cx, cz);

               for (Entry<BlockPos, BlockEntity> entry : chunk.m_62954_().entrySet()) {
                  BlockPos pos = entry.getKey();
                  if (pos.m_123341_() >= aabb.minX()
                     && pos.m_123341_() <= aabb.maxX()
                     && pos.m_123342_() >= aabb.minY()
                     && pos.m_123342_() <= aabb.maxY()
                     && pos.m_123343_() >= aabb.minZ()
                     && pos.m_123343_() <= aabb.maxZ()) {
                     out.add(entry.getValue());
                  }
               }
            }
         }

         return out;
      }
   }

   private static JsonArray collectCannons(CannonControllerBlockEntity controller, JsonObject materialsOut) {
      JsonArray cannons = new JsonArray();

      for (ICannonAccess mount : controller.all()) {
         cannons.add(describeCannon(mount, materialsOut));
      }

      return cannons;
   }

   private static JsonObject describeCannon(ICannonAccess mount, JsonObject materialsOut) {
      JsonObject info = new JsonObject();
      PitchOrientedContraptionEntity poce = mount.taov$getContraption();
      Contraption contraption = poce == null ? null : poce.getContraption();
      if (contraption == null) {
         info.addProperty("type", "unassembled");
         return info;
      } else {
         info.addProperty("type", contraptionTypeName(contraption));
         Map<String, Integer> blockCounts = new LinkedHashMap<>();
         Map<String, Integer> materialCounts = new LinkedHashMap<>();

         for (StructureBlockInfo blockInfo : contraption.getBlocks().values()) {
            BlockState state = blockInfo.f_74676_();
            if (!state.m_60795_()) {
               Block block = state.m_60734_();
               blockCounts.merge(BuiltInRegistries.f_256975_.m_7981_(block).toString(), 1, Integer::sum);
               recordMaterial(block, materialCounts, materialsOut);
               break;
            }
         }

         info.addProperty("primary_material", dominant(materialCounts));
         info.add("material_counts", countsToJson(materialCounts));
         return info;
      }
   }

   private static String contraptionTypeName(Contraption contraption) {
      if (contraption instanceof MountedBigCannonContraption) {
         return "big_cannon";
      } else if (contraption instanceof MountedAutocannonContraption) {
         return "autocannon";
      } else if (contraption instanceof MountedDualCannonContraption) {
         return "dual_cannon";
      } else if (contraption instanceof MountedTorpedoTubeContraption) {
         return "torpedo_tube";
      } else {
         return contraption instanceof MountedProjectileRackContraption ? "projectile_rack" : contraption.getClass().getSimpleName();
      }
   }

   private static void recordMaterial(Block block, Map<String, Integer> counts, JsonObject materialsOut) {
      String name;
      String category;
      JsonObject properties;
      label48: {
         name = null;
         category = null;
         properties = null;
         if (block instanceof BigCannonBlock cannon && cannon.getCannonMaterial() != null) {
            name = cannon.getCannonMaterial().name().toString();
            category = "big_cannon_material";
            properties = cannon.getCannonMaterial().properties().serialize();
            break label48;
         }

         if (block instanceof DualCannonBlock cannon && cannon.getCannonMaterial() != null) {
            name = cannon.getCannonMaterial().name().toString();
            category = "dual_cannon_material";
            properties = cannon.getCannonMaterial().properties().serialize();
            break label48;
         }

         if (block instanceof TorpedoTubeBlock cannon && cannon.getCannonMaterial() != null) {
            name = cannon.getCannonMaterial().name().toString();
            category = "torpedo_tube_material";
            properties = cannon.getCannonMaterial().properties().serialize();
            break label48;
         }

         if (block instanceof ProjectileRackBlock cannon && cannon.getCannonMaterial() != null) {
            name = cannon.getCannonMaterial().name().toString();
            category = "projectile_rack_material";
            properties = cannon.getCannonMaterial().properties().serialize();
            break label48;
         }

         if (block instanceof AutocannonBlock cannon && cannon.getAutocannonMaterial() != null) {
            name = cannon.getAutocannonMaterial().name().toString();
            category = "autocannon_material";
            properties = cannon.getAutocannonMaterial().properties().serialize();
         }
      }

      if (name != null) {
         counts.merge(name, 1, Integer::sum);
         if (!materialsOut.has(name)) {
            JsonObject entry = new JsonObject();
            entry.addProperty("category", category);
            entry.add("properties", properties);
            materialsOut.add(name, entry);
         }
      }
   }

   private static String dominant(Map<String, Integer> counts) {
      return counts.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse("none");
   }

   private static JsonObject countsToJson(Map<String, Integer> counts) {
      JsonObject obj = new JsonObject();
      counts.forEach(obj::addProperty);
      return obj;
   }

   private static JsonArray merge(List<JsonObject> records, ShipSummaryPreset.Collector collector) {
      JsonArray out = new JsonArray();
      if (collector.mergeMode() == ShipSummaryPreset.MergeMode.NONE) {
         for (JsonObject record : records) {
            record.addProperty("count", 1);
            out.add(record);
         }

         return out;
      } else {
         List<String> mergeFields;
         if (collector.mergeMode() == ShipSummaryPreset.MergeMode.ALL_FIELDS) {
            mergeFields = new ArrayList<>(collector.fields().stream().map(ShipSummaryPreset.FieldSpec::outName).toList());
            if (collector.attachCannons()) {
               mergeFields.add("cannons");
            }
         } else {
            mergeFields = collector.mergeFields();
         }

         Map<String, JsonObject> merged = new LinkedHashMap<>();

         for (JsonObject record : records) {
            JsonArray key = new JsonArray();

            for (String field : mergeFields) {
               JsonElement value = record.get(field);
               key.add((JsonElement)(value == null ? JsonNull.INSTANCE : value));
            }

            JsonObject existing = merged.get(key.toString());
            if (existing == null) {
               record.addProperty("count", 1);
               merged.put(key.toString(), record);
            } else {
               existing.addProperty("count", existing.get("count").getAsInt() + 1);
            }
         }

         merged.values().forEach(out::add);
         return out;
      }
   }

   private static String sanitizeFileName(String name) {
      return name.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
   }

   private ShipSummarizer() {
   }
}
