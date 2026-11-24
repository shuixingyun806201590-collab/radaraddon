package com.verr1.taov.unstable.data.schematic;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.DebugUtils;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.valkyrienskies.core.api.ships.ServerShip;

public class AIServerSchematics {
   public static final String SCHEMATICS_KEY = "schematicsKey";
   public static final String SCHEMATICS_CONTENT = "schematicsContent";
   public static final String SCHEMATICS_FOLDER = "ai_schematics";
   private final Map<SchematicKey, AISchematic> LOADED_SCHEMATICS = new HashMap<>();

   public List<String> getAvailableNamespaces() {
      return this.LOADED_SCHEMATICS.keySet().stream().map(k -> k.namespace).toList();
   }

   public List<String> getAvailableNames(String namespace) {
      return this.LOADED_SCHEMATICS.keySet().stream().filter(k -> k.namespace.equals(namespace)).map(k -> k.name).toList();
   }

   public AISchematic getLoaded(SchematicKey key) {
      return this.LOADED_SCHEMATICS.get(key);
   }

   public void reload() {
      this.LOADED_SCHEMATICS.clear();
      this.loadSchematics(ControlCraftServer.INSTANCE);
   }

   public void loadSchematics(MinecraftServer server) {
      List<CompoundTag> nbtFiles = loadAllNBTFilesFromFolder("ai_schematics", server);
      nbtFiles.forEach(tag -> {
         if (!tag.m_128441_("schematicsKey")) {
            ControlCraft.LOGGER.error("NBT file does not contain the required key. Skipping.");
         } else {
            CompoundTag schematicKeyTag = tag.m_128469_("schematicsKey");
            CompoundTag schematicContentTag = tag.m_128469_("schematicsContent");
            SchematicKey key = SchematicKey.deserialize(schematicKeyTag);
            if (this.LOADED_SCHEMATICS.containsKey(key)) {
               ControlCraft.LOGGER.warn("Schematic with key {} already loaded. Skipping duplicate.", key);
            } else {
               AISchematic schematic = AISchematic.deserialize(schematicContentTag);
               this.LOADED_SCHEMATICS.put(key, schematic);
            }
         }
      });
   }

   public void saveSchematics(SchematicKey key, AISchematic schematic) {
      CompoundTag total = CompoundTagBuilder.create()
         .withCompound("schematicsKey", key.serialize())
         .withCompound("schematicsContent", schematic.serialize())
         .build();
      saveNBTFile("ai_schematics", key.getFullName(), total, ServerLifecycleHooks.getCurrentServer());
   }

   public void createSchematicsAsync(WorldBlockPos center, ServerShip ship, String namespace, String name) {
      CompletableFuture.<AISchematic>supplyAsync(() -> {
         try {
            SchematicKey key = new SchematicKey(namespace, name);
            AISchematic schematics = AISchematic.create(ship, center.pos(), center.level(ServerLifecycleHooks.getCurrentServer()));
            this.saveSchematics(key, schematics);
            return schematics;
         } catch (Exception var7) {
            ControlCraft.LOGGER.error("Failed to create schematics for ship at {}", center, var7);
            DebugUtils.stackTrace(var7);
            return null;
         }
      }).thenAcceptAsync(schematic -> {
         SchematicKey key = new SchematicKey(namespace, name);
         if (schematic != null) {
            this.LOADED_SCHEMATICS.put(key, schematic);
            ControlCraft.LOGGER.info("Successfully created and saved schematics for ship at {}", center);
         } else {
            ControlCraft.LOGGER.error("Failed to create schematics for ship at {}", center);
         }
      }, ServerLifecycleHooks.getCurrentServer());
   }

   public static void saveNBTFile(String directory, String name, CompoundTag tag, MinecraftServer server) {
      try {
         File worldDir = server.m_6237_();
         String relativePath = "ai_schematics";
         File targetDir = new File(worldDir, relativePath);
         if (!targetDir.exists()) {
            targetDir.mkdirs();
         }

         String fileName = name + ".nbt";
         File targetFile = new File(targetDir, fileName);

         try (FileOutputStream outputStream = new FileOutputStream(targetFile)) {
            NbtIo.m_128947_(tag, outputStream);
            ControlCraft.LOGGER.info("Successfully wrote NBT file: {}", targetFile.getPath());
         } catch (Exception var14) {
            ControlCraft.LOGGER.error("Failed to write NBT file: {}", targetFile.getPath());
            DebugUtils.stackTrace(var14);
         }
      } catch (Exception var15) {
         ControlCraft.LOGGER.error("Failed to prepare NBT file directory: {}", directory);
         DebugUtils.stackTrace(var15);
      }
   }

   public static Map<ResourceLocation, CompoundTag> loadAllNBTFiles(String modId, String directory, MinecraftServer server) {
      Map<ResourceLocation, CompoundTag> nbtFiles = new HashMap<>();

      try {
         if (server == null) {
            throw new IllegalStateException("Cannot load NBT files: No server instance available.");
         }

         ResourceManager resourceManager = server.m_177941_();

         try {
            String path = "data/" + modId + "/" + directory;
            Predicate<ResourceLocation> nbtFilter = locationx -> locationx.m_135815_().endsWith(".nbt");
            Map<ResourceLocation, Resource> resources = resourceManager.m_214159_(path, nbtFilter);

            for (Entry<ResourceLocation, Resource> entry : resources.entrySet()) {
               ResourceLocation location = entry.getKey();
               Resource resource = entry.getValue();

               try (InputStream inputStream = resource.m_215507_()) {
                  CompoundTag nbtData = NbtIo.m_128939_(inputStream);
                  nbtFiles.put(location, nbtData);
                  System.out.println("Loaded NBT file: " + location);
               } catch (Exception var17) {
                  System.err.println("Failed to load NBT file: " + location);
                  DebugUtils.stackTrace(var17);
               }
            }
         } catch (Exception var18) {
            System.err.println("Failed to scan NBT directory: " + directory);
            DebugUtils.stackTrace(var18);
         }
      } catch (Exception var19) {
         System.err.println("Failed to scan NBT directory: " + directory);
         DebugUtils.stackTrace(var19);
      }

      return nbtFiles;
   }

   public static List<CompoundTag> loadAllNBTFilesFromFolder(String directory, MinecraftServer server) {
      try {
         File worldDir = server.m_6237_();
         String relativePath = "ai_schematics";
         File targetDir = new File(worldDir, relativePath);
         if (!targetDir.exists()) {
            targetDir.mkdirs();
         }

         File[] files = targetDir.listFiles((dir, name) -> name.endsWith(".nbt"));
         if (files == null) {
            ControlCraft.LOGGER.error("No NBT files found in directory: {}", targetDir.getPath());
            return List.of();
         } else {
            List<CompoundTag> nbtTags = new ArrayList<>();

            for (File file : files) {
               try (InputStream inputStream = new FileInputStream(file)) {
                  CompoundTag nbtData = NbtIo.m_128939_(inputStream);
                  nbtTags.add(nbtData);
                  ControlCraft.LOGGER.info("Loaded NBT file: {}", file.getPath());
               } catch (Exception var16) {
                  ControlCraft.LOGGER.error("Failed to load NBT file: {}", file.getPath());
                  DebugUtils.stackTrace(var16);
               }
            }

            return nbtTags;
         }
      } catch (Exception var17) {
         ControlCraft.LOGGER.error("Failed to prepare NBT file directory: {}", directory);
         DebugUtils.stackTrace(var17);
         return List.of();
      }
   }
}
