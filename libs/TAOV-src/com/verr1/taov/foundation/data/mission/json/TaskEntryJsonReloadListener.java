package com.verr1.taov.foundation.data.mission.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.index.TaovMissionTasks;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

public class TaskEntryJsonReloadListener extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   public static final TaskEntryJsonReloadListener INSTANCE = new TaskEntryJsonReloadListener();
   private Map<String, List<TaskEntry>> allMissionTasks = new HashMap<>();

   public TaskEntryJsonReloadListener() {
      super(GSON, "task_entries");
   }

   public Map<String, List<TaskEntry>> getAllMissionTasks() {
      return this.allMissionTasks;
   }

   public List<TaskEntry> get(String key) {
      return this.allMissionTasks.getOrDefault(key, List.of());
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager rm, ProfilerFiller profiler) {
      Map<String, List<TaskEntry>> loaded = new HashMap<>();

      for (Entry<ResourceLocation, JsonElement> e : jsonMap.entrySet()) {
         ResourceLocation fileId = e.getKey();

         try {
            JsonObject root = e.getValue().getAsJsonObject();
            ResourceLocation groupId = fileId;
            if (root.has("group")) {
               groupId = new ResourceLocation(root.get("group").getAsString());
            }

            List<TaskEntry> entries = new ArrayList<>();
            Set<ResourceLocation> visiting = new HashSet<>();
            collectEntriesFromFile(groupId, fileId, root, jsonMap, visiting, entries);
            if (!entries.isEmpty()) {
               loaded.computeIfAbsent(groupId.toString(), k -> new ArrayList<>()).addAll(entries);
            }
         } catch (Exception var12) {
            TaovMod.LOGGER.error("Failed to load task entry json: {}", e.getKey(), var12);
         }
      }

      Map<String, List<TaskEntry>> frozen = new HashMap<>();

      for (Entry<String, List<TaskEntry>> ent : loaded.entrySet()) {
         frozen.put(ent.getKey(), Collections.unmodifiableList(ent.getValue()));
      }

      this.allMissionTasks = Collections.unmodifiableMap(frozen);
      TaovMod.LOGGER.info("Loaded {} task entry groups.", this.allMissionTasks.size());
   }

   private static TaskEntry parseOneEntry(ResourceLocation groupId, JsonObject obj) {
      String type = obj.get("type").getAsString();
      int value = obj.has("value") ? obj.get("value").getAsInt() : 0;
      int weight = obj.has("weight") ? obj.get("weight").getAsInt() : 1;
      int requiredLevel = obj.has("requiredLevel") ? obj.get("requiredLevel").getAsInt() : 1;
      Set<String> tags = parseTags(obj);
      JsonObject params = obj.has("params") ? obj.getAsJsonObject("params") : new JsonObject();
      AbstractMissionTask task = TaovMissionTasks.create(type, false);
      if (task == null) {
         throw new IllegalArgumentException("Unknown task type: " + type);
      } else {
         if (task instanceof JsonConfigurable jc) {
            jc.loadFromJson(params);
         } else if (params.size() > 0) {
            throw new IllegalStateException("Task type '" + type + "' has params but not JsonConfigurable");
         }

         return new TaskEntry(groupId, type, value, weight, requiredLevel, tags, task);
      }
   }

   private static void collectEntriesFromFile(
      ResourceLocation groupId,
      ResourceLocation currentFileId,
      JsonObject root,
      Map<ResourceLocation, JsonElement> jsonMap,
      Set<ResourceLocation> visiting,
      List<TaskEntry> out
   ) {
      if (!visiting.add(currentFileId)) {
         throw new IllegalStateException("Circular append detected at " + currentFileId);
      } else {
         if (root.has("append") && root.get("append").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("append")) {
               ResourceLocation includeId = new ResourceLocation(el.getAsString());
               JsonElement included = jsonMap.get(includeId);
               if (included == null || !included.isJsonObject()) {
                  throw new IllegalArgumentException("Included task entry file not found: " + includeId);
               }

               collectEntriesFromFile(groupId, includeId, included.getAsJsonObject(), jsonMap, visiting, out);
            }
         }

         if (root.has("entries") && root.get("entries").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("entries")) {
               if (el.isJsonObject()) {
                  out.add(parseOneEntry(groupId, el.getAsJsonObject()));
               }
            }
         } else if (root.has("type")) {
            out.add(parseOneEntry(groupId, root));
         }

         visiting.remove(currentFileId);
      }
   }

   private static Set<String> parseTags(JsonObject root) {
      if (!root.has("tags")) {
         return Set.of();
      } else {
         Set<String> out = new HashSet<>();

         for (JsonElement el : root.getAsJsonArray("tags")) {
            out.add(el.getAsString());
         }

         return out;
      }
   }
}
