package com.verr1.taov.foundation.data.mission.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.index.TaovMissionRewards;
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

public class RewardEntryJsonReloadListener extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   public static final RewardEntryJsonReloadListener INSTANCE = new RewardEntryJsonReloadListener();
   private Map<String, List<RewardEntry>> allMissionRewards = Map.of();

   public RewardEntryJsonReloadListener() {
      super(GSON, "reward_entries");
   }

   public Map<String, List<RewardEntry>> getAllMissionRewards() {
      return this.allMissionRewards;
   }

   public List<RewardEntry> get(String key) {
      return this.allMissionRewards.getOrDefault(key, List.of());
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager rm, ProfilerFiller profiler) {
      Map<String, List<RewardEntry>> loaded = new HashMap<>();

      for (Entry<ResourceLocation, JsonElement> e : jsonMap.entrySet()) {
         ResourceLocation fileId = e.getKey();

         try {
            JsonObject root = e.getValue().getAsJsonObject();
            ResourceLocation groupId = fileId;
            if (root.has("group")) {
               groupId = new ResourceLocation(root.get("group").getAsString());
            }

            List<RewardEntry> entries = new ArrayList<>();
            Set<ResourceLocation> visiting = new HashSet<>();
            collectEntriesFromFile(groupId, fileId, root, jsonMap, visiting, entries);
            String key = groupId.toString();
            boolean replace = root.has("replace") && root.get("replace").getAsBoolean();
            if (replace) {
               loaded.put(key, new ArrayList<>());
            }

            if (!entries.isEmpty()) {
               loaded.computeIfAbsent(key, k -> new ArrayList<>()).addAll(entries);
            }
         } catch (Exception var14) {
            TaovMod.LOGGER.error("Failed to load reward entry json: {}", e.getKey(), var14);
         }
      }

      Map<String, List<RewardEntry>> frozen = new HashMap<>();

      for (Entry<String, List<RewardEntry>> ent : loaded.entrySet()) {
         frozen.put(ent.getKey(), Collections.unmodifiableList(ent.getValue()));
      }

      this.allMissionRewards = Collections.unmodifiableMap(frozen);
      TaovMod.LOGGER.info("Loaded {} reward entry groups.", this.allMissionRewards.size());
   }

   private static RewardEntry parseOneEntry(ResourceLocation groupId, JsonObject obj) {
      String type = obj.get("type").getAsString();
      int value = obj.has("value") ? obj.get("value").getAsInt() : 0;
      int weight = obj.has("weight") ? obj.get("weight").getAsInt() : 1;
      int requiredLevel = obj.has("requiredLevel") ? obj.get("requiredLevel").getAsInt() : 1;
      Set<String> tags = parseTags(obj);
      JsonObject params = obj.has("params") ? obj.getAsJsonObject("params") : new JsonObject();
      AbstractMissionReward reward = TaovMissionRewards.create(type);
      if (reward == null) {
         throw new IllegalArgumentException("Unknown reward type: " + type);
      } else {
         if (reward instanceof JsonConfigurable jc) {
            jc.loadFromJson(params);
         } else if (params.size() > 0) {
            throw new IllegalStateException("Reward type '" + type + "' has params but not JsonConfigurable");
         }

         return new RewardEntry(groupId, type, value, weight, requiredLevel, tags, reward);
      }
   }

   private static void collectEntriesFromFile(
      ResourceLocation groupId,
      ResourceLocation currentFileId,
      JsonObject root,
      Map<ResourceLocation, JsonElement> jsonMap,
      Set<ResourceLocation> visiting,
      List<RewardEntry> out
   ) {
      if (!visiting.add(currentFileId)) {
         throw new IllegalStateException("Circular append/include detected: " + currentFileId);
      } else {
         if (root.has("append") && root.get("append").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("append")) {
               ResourceLocation includeId = new ResourceLocation(el.getAsString());
               JsonElement included = jsonMap.get(includeId);
               if (included == null || !included.isJsonObject()) {
                  throw new IllegalArgumentException("Included reward file not found: " + includeId);
               }

               JsonObject includedRoot = included.getAsJsonObject();
               collectEntriesFromFile(groupId, includeId, includedRoot, jsonMap, visiting, out);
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
