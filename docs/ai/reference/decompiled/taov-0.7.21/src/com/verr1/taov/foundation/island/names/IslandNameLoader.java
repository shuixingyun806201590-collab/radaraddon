package com.verr1.taov.foundation.island.names;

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

public class IslandNameLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "island_names";
   public static final IslandNameLoader INSTANCE = new IslandNameLoader();
   private Map<String, List<IslandName>> offersByCategory = Map.of();

   private IslandNameLoader() {
      super(GSON, "island_names");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Object2ObjectOpenHashMap<String, List<IslandName>> out = new Object2ObjectOpenHashMap();
      jsonMap.forEach((resLoc, json) -> {
         try {
            IslandNameJson[] arr = (IslandNameJson[])GSON.fromJson(json, IslandNameJson[].class);
            List<IslandName> list = new ArrayList<>();
            if (arr != null) {
               for (IslandNameJson j : arr) {
                  list.add(IslandNameConverter.toVehicleUnit(j));
               }
            }

            String categoryKey = resLoc.m_135827_() + ":" + resLoc.m_135815_();
            out.put(categoryKey, Collections.unmodifiableList(list));
         } catch (Exception var9) {
            TaovMod.LOGGER.error("Failed to parse ai vehicle {}: {}", resLoc, var9.toString());
         }
      });
      this.offersByCategory = Collections.unmodifiableMap(out);
      TaovMod.LOGGER.info("taov Loaded {} shipdock categories", this.offersByCategory.size());
   }

   public List<IslandName> get(String categoryKey) {
      return this.offersByCategory.getOrDefault(categoryKey, List.of());
   }

   public Set<String> categories() {
      return this.offersByCategory.keySet();
   }

   public Map<String, List<IslandName>> view() {
      return this.offersByCategory;
   }
}
