package com.verr1.taov.foundation.island.shipdock;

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

public class IslandShipdockUnitLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "island_shipdock";
   public static final IslandShipdockUnitLoader INSTANCE = new IslandShipdockUnitLoader();
   private Map<String, List<IslandShipdockUnit>> offersByCategory = Map.of();

   private IslandShipdockUnitLoader() {
      super(GSON, "island_shipdock");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Object2ObjectOpenHashMap<String, List<IslandShipdockUnit>> out = new Object2ObjectOpenHashMap();
      jsonMap.forEach((resLoc, json) -> {
         try {
            IslandShipdockUnitJson[] arr = (IslandShipdockUnitJson[])GSON.fromJson(json, IslandShipdockUnitJson[].class);
            List<IslandShipdockUnit> list = new ArrayList<>();
            if (arr != null) {
               for (IslandShipdockUnitJson j : arr) {
                  list.add(IslandShipdockUnitConverter.toVehicleUnit(j));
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

   public List<IslandShipdockUnit> get(String categoryKey) {
      return this.offersByCategory.getOrDefault(categoryKey, List.of());
   }

   public Set<String> categories() {
      return this.offersByCategory.keySet();
   }

   public Map<String, List<IslandShipdockUnit>> view() {
      return this.offersByCategory;
   }
}
