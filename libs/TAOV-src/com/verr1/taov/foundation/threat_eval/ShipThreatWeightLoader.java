package com.verr1.taov.foundation.threat_eval;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.verr1.taov.TaovMod;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

public class ShipThreatWeightLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "threat_eval/weights";
   public static final ShipThreatWeightLoader INSTANCE = new ShipThreatWeightLoader();
   private Map<String, Double> weightsByBlockId = Map.of();

   private ShipThreatWeightLoader() {
      super(GSON, "threat_eval/weights");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Map<String, Double> out = new HashMap<>();
      jsonMap.forEach((resourceLocation, json) -> {
         try {
            if (json.isJsonArray()) {
               for (JsonElement element : json.getAsJsonArray()) {
                  this.parseEntry(resourceLocation, element, out);
               }

               return;
            }

            this.parseEntry(resourceLocation, json, out);
         } catch (Exception var7) {
            TaovMod.LOGGER.error("Failed to parse ship threat weights {}: {}", resourceLocation, var7.toString());
         }
      });
      this.weightsByBlockId = Collections.unmodifiableMap(out);
      TaovMod.LOGGER.info("Loaded {} ship threat block weights", this.weightsByBlockId.size());
   }

   public OptionalDouble weightFor(String blockId) {
      Double weight = this.weightsByBlockId.get(blockId);
      return weight == null ? OptionalDouble.empty() : OptionalDouble.of(weight);
   }

   private void parseEntry(ResourceLocation source, JsonElement jsonElement, Map<String, Double> out) {
      if (!jsonElement.isJsonObject()) {
         throw new IllegalArgumentException("Expected object in " + source);
      } else {
         JsonObject object = jsonElement.getAsJsonObject();
         String blockId = GsonHelper.m_13906_(object, "block");
         double weight = GsonHelper.m_144784_(object, "weight");
         if (weight < 0.0) {
            TaovMod.LOGGER.warn("Ignoring negative ship threat weight {} from {}", blockId, source);
         } else {
            out.put(blockId, weight);
         }
      }
   }
}
