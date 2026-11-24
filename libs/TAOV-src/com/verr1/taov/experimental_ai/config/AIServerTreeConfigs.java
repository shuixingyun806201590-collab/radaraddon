package com.verr1.taov.experimental_ai.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.verr1.taov.TaovMod;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.server.ServerLifecycleHooks;

public class AIServerTreeConfigs {
   public static final String AI_CONFIG_ROOT = "ai_config";
   private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
   private final String domainName;
   private final Supplier<Set<String>> typeIds;
   private final Function<String, AirPersistedConfig> defaultProfileFactory;
   private final Function<String, AirTreeConfigSchema> schemaFactory;
   private final Map<String, AirPersistedConfig> loadedConfigs = new LinkedHashMap<>();
   private long revision = 0L;

   public AIServerTreeConfigs(
      String domainName,
      Supplier<Set<String>> typeIds,
      Function<String, AirPersistedConfig> defaultProfileFactory,
      Function<String, AirTreeConfigSchema> schemaFactory
   ) {
      this.domainName = domainName != null && !domainName.isBlank() ? domainName.trim() : "default";
      this.typeIds = typeIds == null ? Set::of : typeIds;
      this.defaultProfileFactory = defaultProfileFactory;
      this.schemaFactory = schemaFactory;
   }

   public synchronized void reload() {
      this.reload(ServerLifecycleHooks.getCurrentServer());
   }

   public synchronized void reload(MinecraftServer server) {
      this.loadConfigs(server);
   }

   public synchronized void loadConfigs(MinecraftServer server) {
      if (server != null) {
         Set<String> registeredTypeIds = this.registeredTypeIds();
         File configDir = this.ensureConfigDirectory(server);
         Path configRoot = configDir.toPath().toAbsolutePath().normalize();
         this.bootstrapMissingConfigs(configDir, registeredTypeIds);
         Map<String, AirPersistedConfig> reloaded = new LinkedHashMap<>();
         File[] files = configDir.listFiles((dir, name) -> name.endsWith(".json"));
         if (files != null) {
            for (File file : files) {
               AirPersistedConfig config = this.readConfig(file, configRoot, registeredTypeIds);
               if (config != null) {
                  reloaded.put(config.treeTypeId(), config);
               }
            }
         }

         this.loadedConfigs.clear();
         this.loadedConfigs.putAll(reloaded);
         this.revision++;
         TaovMod.LOGGER.info("Loaded {} {} AI config profiles from {}", new Object[]{this.loadedConfigs.size(), this.domainName, configDir.getPath()});
      }
   }

   public synchronized Optional<AirPersistedConfig> getLoaded(String treeTypeId) {
      AirPersistedConfig config = this.loadedConfigs.get(treeTypeId);
      return config == null ? Optional.empty() : Optional.of(config.copy());
   }

   public synchronized Optional<AirTreeConfig> configFor(String treeTypeId) {
      return this.getLoaded(treeTypeId).map(AirPersistedConfig::values);
   }

   public synchronized Map<String, AirPersistedConfig> view() {
      Map<String, AirPersistedConfig> copy = new LinkedHashMap<>();
      this.loadedConfigs.forEach((typeId, config) -> copy.put(typeId, config.copy()));
      return Collections.unmodifiableMap(copy);
   }

   public synchronized long revision() {
      return this.revision;
   }

   public synchronized int loadedCount() {
      return this.loadedConfigs.size();
   }

   public String domainName() {
      return this.domainName;
   }

   private Set<String> registeredTypeIds() {
      Set<String> supplied = this.typeIds.get();
      if (supplied != null && !supplied.isEmpty()) {
         Set<String> out = new TreeSet<>();

         for (String typeId : supplied) {
            if (typeId != null && !typeId.isBlank()) {
               out.add(typeId.trim());
            }
         }

         return Set.copyOf(out);
      } else {
         return Set.of();
      }
   }

   private File ensureConfigDirectory(MinecraftServer server) {
      File worldDir = server.m_6237_();
      File configDir = new File(new File(worldDir, "ai_config"), this.domainName);
      if (!configDir.exists() && !configDir.mkdirs()) {
         TaovMod.LOGGER.warn("Failed to create {} AI config directory at {}", this.domainName, configDir.getPath());
      }

      return configDir;
   }

   private void bootstrapMissingConfigs(File configDir, Set<String> registeredTypeIds) {
      if (this.defaultProfileFactory != null && !registeredTypeIds.isEmpty()) {
         for (String typeId : new TreeSet<>(registeredTypeIds)) {
            File configFile = new File(configDir, typeId + ".json");
            if (!configFile.exists()) {
               this.writeConfig(configFile, this.defaultProfileFactory.apply(typeId));
            }
         }
      }
   }

   private AirPersistedConfig readConfig(File file, Path configRoot, Set<String> registeredTypeIds) {
      try {
         JsonObject root = this.resolveMergedRoot(file.toPath(), configRoot, new HashSet<>());
         String fileTypeId = this.stripExtension(file.getName());
         String treeTypeId = root.has("treeTypeId") ? root.get("treeTypeId").getAsString() : fileTypeId;
         if (!registeredTypeIds.contains(treeTypeId)) {
            TaovMod.LOGGER.warn("Ignoring {} AI config {} because tree type {} is not registered", new Object[]{this.domainName, file.getName(), treeTypeId});
            return null;
         } else {
            Map<String, AirTreeConfigField> fieldsByKey = this.fieldsByKey(this.schemaFor(treeTypeId));
            AirTreeConfig values = new AirTreeConfig();
            JsonObject valuesObject = root.has("values") && root.get("values").isJsonObject() ? root.getAsJsonObject("values") : new JsonObject();
            JsonObject importantValuesObject = root.has("importantValues") && root.get("importantValues").isJsonObject()
               ? root.getAsJsonObject("importantValues")
               : new JsonObject();
            this.readValuesIntoConfig(values, valuesObject, fieldsByKey);
            this.readValuesIntoConfig(values, importantValuesObject, fieldsByKey);
            return new AirPersistedConfig(treeTypeId, values);
         }
      } catch (Exception var11) {
         TaovMod.LOGGER.error("Failed to load {} AI config {}", new Object[]{this.domainName, file.getPath(), var11});
         return null;
      }
   }

   private void readValuesIntoConfig(AirTreeConfig config, JsonObject valuesObject, Map<String, AirTreeConfigField> fieldsByKey) {
      if (valuesObject != null) {
         for (Entry<String, JsonElement> entry : valuesObject.entrySet()) {
            AirTreeConfigField field = fieldsByKey.get(entry.getKey());
            Object value = this.deserializeValue(entry.getValue(), field == null ? null : field.typeName());
            if (value != null) {
               config.set(entry.getKey(), value);
            }
         }
      }
   }

   private JsonObject resolveMergedRoot(Path file, Path configRoot, Set<Path> visiting) throws IOException {
      Path normalized = file.toAbsolutePath().normalize();
      if (!normalized.startsWith(configRoot)) {
         throw new IllegalArgumentException("AI config include escapes config root: " + normalized);
      } else if (!Files.exists(normalized)) {
         throw new IllegalArgumentException("AI config file not found: " + normalized);
      } else if (!visiting.add(normalized)) {
         throw new IllegalStateException("Circular AI config include detected at " + normalized);
      } else {
         JsonObject var21;
         try (Reader reader = Files.newBufferedReader(normalized, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
               throw new IllegalArgumentException("AI config root must be a JSON object: " + normalized);
            }

            JsonObject currentRoot = parsed.getAsJsonObject();
            JsonObject merged = new JsonObject();

            for (String include : this.readIncludes(currentRoot)) {
               Path includePath = this.resolveIncludePath(normalized.getParent(), include);
               JsonObject includedRoot = this.resolveMergedRoot(includePath, configRoot, visiting);
               this.deepMergeInto(merged, includedRoot);
            }

            JsonObject currentWithoutIncludes = currentRoot.deepCopy();
            currentWithoutIncludes.remove("includes");
            this.deepMergeInto(merged, currentWithoutIncludes);
            var21 = merged;
         } finally {
            visiting.remove(normalized);
         }

         return var21;
      }
   }

   private Set<String> readIncludes(JsonObject root) {
      if (root != null && root.has("includes")) {
         JsonElement includes = root.get("includes");
         Set<String> out = new LinkedHashSet<>();
         if (includes.isJsonPrimitive() && includes.getAsJsonPrimitive().isString()) {
            out.add(includes.getAsString());
            return out;
         } else if (!includes.isJsonArray()) {
            throw new IllegalArgumentException("AI config includes must be a string or string array");
         } else {
            for (JsonElement element : includes.getAsJsonArray()) {
               if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                  throw new IllegalArgumentException("AI config include entries must be strings");
               }

               out.add(element.getAsString());
            }

            return out;
         }
      } else {
         return Set.of();
      }
   }

   private Path resolveIncludePath(Path baseDir, String include) {
      String normalizedInclude = include.endsWith(".json") ? include : include + ".json";
      return baseDir.resolve(normalizedInclude).normalize();
   }

   private void deepMergeInto(JsonObject base, JsonObject overlay) {
      for (Entry<String, JsonElement> entry : overlay.entrySet()) {
         String key = entry.getKey();
         JsonElement overlayValue = entry.getValue();
         if (base.has(key) && base.get(key).isJsonObject() && overlayValue != null && overlayValue.isJsonObject()) {
            this.deepMergeInto(base.getAsJsonObject(key), overlayValue.getAsJsonObject());
         } else {
            base.add(key, overlayValue == null ? null : overlayValue.deepCopy());
         }
      }
   }

   private void writeConfig(File file, AirPersistedConfig config) {
      if (config != null) {
         JsonObject root = new JsonObject();
         root.addProperty("treeTypeId", config.treeTypeId());
         AirTreeConfigSchema schema = this.schemaFor(config.treeTypeId());
         Map<String, AirTreeConfigField> fieldsByKey = this.fieldsByKey(schema);
         JsonObject importantValues = new JsonObject();
         JsonObject values = new JsonObject();
         config.values().values().forEach((key, value) -> {
            JsonElement jsonValue = this.serializeValue(value);
            if (jsonValue != null) {
               AirTreeConfigField field = fieldsByKey.get(key);
               if (field != null && field.importance() > 0) {
                  importantValues.add(key, jsonValue);
               } else {
                  values.add(key, jsonValue);
               }
            }
         });
         if (importantValues.size() > 0) {
            root.add("importantValues", importantValues);
         }

         root.add("values", values);
         JsonArray schemaJson = this.schemaJson(schema);
         if (!schemaJson.isEmpty()) {
            root.add("schema", schemaJson);
         }

         try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            GSON.toJson(root, writer);
         } catch (IOException var14) {
            TaovMod.LOGGER.error("Failed to write {} AI config {}", new Object[]{this.domainName, file.getPath(), var14});
         }
      }
   }

   private AirTreeConfigSchema schemaFor(String treeTypeId) {
      if (this.schemaFactory == null) {
         return new AirTreeConfigSchema(treeTypeId, List.of());
      } else {
         AirTreeConfigSchema schema = this.schemaFactory.apply(treeTypeId);
         return schema == null ? new AirTreeConfigSchema(treeTypeId, List.of()) : schema;
      }
   }

   private Map<String, AirTreeConfigField> fieldsByKey(AirTreeConfigSchema schema) {
      Map<String, AirTreeConfigField> fieldsByKey = new LinkedHashMap<>();
      if (schema == null) {
         return fieldsByKey;
      } else {
         for (AirTreeConfigField field : schema.fields()) {
            fieldsByKey.put(field.key(), field);
         }

         return fieldsByKey;
      }
   }

   private JsonArray schemaJson(AirTreeConfigSchema schema) {
      JsonArray schemaJson = new JsonArray();
      if (schema == null) {
         return schemaJson;
      } else {
         for (AirTreeConfigField field : schema.fields()) {
            JsonObject fieldJson = new JsonObject();
            fieldJson.addProperty("key", field.key());
            fieldJson.addProperty("nodePath", field.nodePath());
            fieldJson.addProperty("fieldName", field.fieldName());
            fieldJson.addProperty("typeName", field.typeName());
            JsonElement defaultValue = this.serializeValue(field.defaultValue());
            if (defaultValue != null) {
               fieldJson.add("defaultValue", defaultValue);
            }

            fieldJson.addProperty("description", field.description());
            if (field.importance() > 0) {
               fieldJson.addProperty("importance", field.importance());
            }

            this.addFiniteDouble(fieldJson, "min", field.min());
            this.addFiniteDouble(fieldJson, "max", field.max());
            schemaJson.add(fieldJson);
         }

         return schemaJson;
      }
   }

   private void addFiniteDouble(JsonObject target, String key, double value) {
      if (!Double.isNaN(value) && !Double.isInfinite(value)) {
         target.addProperty(key, value);
      }
   }

   private JsonElement serializeValue(Object value) {
      if (value == null) {
         return null;
      } else if (value instanceof Number number) {
         return new JsonPrimitive(number);
      } else {
         return value instanceof Boolean bool ? new JsonPrimitive(bool) : new JsonPrimitive(String.valueOf(value));
      }
   }

   private Object deserializeValue(JsonElement value, String typeName) {
      if (value == null || value.isJsonNull()) {
         return null;
      } else if (typeName != null) {
         return this.deserializeTypedValue(value, typeName);
      } else if (!value.isJsonPrimitive()) {
         return null;
      } else {
         JsonPrimitive primitive = value.getAsJsonPrimitive();
         if (primitive.isBoolean()) {
            return primitive.getAsBoolean();
         } else if (primitive.isNumber()) {
            double numeric = primitive.getAsDouble();
            return Math.rint(numeric) == numeric && numeric >= -2.1474836E9F && numeric <= 2.147483647E9 ? (int)numeric : numeric;
         } else {
            return primitive.isString() ? primitive.getAsString() : null;
         }
      }
   }

   private Object deserializeTypedValue(JsonElement value, String typeName) {
      return switch (typeName) {
         case "double", "Double", "float", "Float" -> value.getAsDouble();
         case "int", "Integer", "long", "Long", "short", "Short", "byte", "Byte" -> value.getAsInt();
         case "boolean", "Boolean" -> value.getAsBoolean();
         case "String" -> value.getAsString();
         default -> this.deserializeValue(value, null);
      };
   }

   private String stripExtension(String fileName) {
      int dot = fileName.lastIndexOf(46);
      return dot >= 0 ? fileName.substring(0, dot) : fileName;
   }
}
