package com.verr1.taov.blocks.ai_spawner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.verr1.taov.TaovMod;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

public class AIVehicleUnitLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "ai_vehicles";
   public static final AIVehicleUnitLoader INSTANCE = new AIVehicleUnitLoader();
   private Map<String, List<AIVehicleUnit>> offersByCategory = Map.of();

   private AIVehicleUnitLoader() {
      super(GSON, "ai_vehicles");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Object2ObjectOpenHashMap<String, List<AIVehicleUnit>> out = new Object2ObjectOpenHashMap();
      jsonMap.forEach((resLoc, json) -> {
         try {
            AIVehicleUnitJson[] arr = (AIVehicleUnitJson[])GSON.fromJson(json, AIVehicleUnitJson[].class);
            List<AIVehicleUnit> list = new ArrayList<>();
            if (arr != null) {
               for (AIVehicleUnitJson j : arr) {
                  list.add(AIVehicleUnitConverter.toVehicleUnit(j));
               }
            }

            String categoryKey = resLoc.m_135827_() + ":" + resLoc.m_135815_();
            out.put(categoryKey, Collections.unmodifiableList(list));
         } catch (Exception var9) {
            TaovMod.LOGGER.error("Failed to parse ai vehicle {}: {}", resLoc, var9.toString());
         }
      });
      this.offersByCategory = Collections.unmodifiableMap(out);
      TaovMod.LOGGER.info("taov Loaded {} ai vehicle categories", this.offersByCategory.size());
   }

   public List<AIVehicleUnit> get(String categoryKey) {
      return this.offersByCategory.getOrDefault(categoryKey, List.of());
   }

   public Set<String> categories() {
      return this.offersByCategory.keySet();
   }

   public Map<String, List<AIVehicleUnit>> view() {
      return this.offersByCategory;
   }
}
