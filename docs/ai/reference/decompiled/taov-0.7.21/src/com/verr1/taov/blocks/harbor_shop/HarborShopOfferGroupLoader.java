package com.verr1.taov.blocks.harbor_shop;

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

public class HarborShopOfferGroupLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "shop_offer_groups";
   public static final HarborShopOfferGroupLoader INSTANCE = new HarborShopOfferGroupLoader();
   private Map<String, List<HarborShopOffersGroup>> offersByCategory = Map.of();

   private HarborShopOfferGroupLoader() {
      super(GSON, "shop_offer_groups");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Object2ObjectOpenHashMap<String, List<HarborShopOffersGroup>> out = new Object2ObjectOpenHashMap();
      jsonMap.forEach((resLoc, json) -> {
         try {
            HarborShopOfferGroupJson[] arr = (HarborShopOfferGroupJson[])GSON.fromJson(json, HarborShopOfferGroupJson[].class);
            List<HarborShopOffersGroup> list = new ArrayList<>();
            if (arr != null) {
               for (HarborShopOfferGroupJson j : arr) {
                  list.add(HarborShopOfferGroupJson.toOfferGroup(j));
               }
            }

            String categoryKey = resLoc.m_135827_() + ":" + resLoc.m_135815_();
            out.put(categoryKey, Collections.unmodifiableList(list));
         } catch (Exception var9) {
            TaovMod.LOGGER.error("Failed to parse harbor offers {}: {}", resLoc, var9.toString());
         }
      });
      this.offersByCategory = Collections.unmodifiableMap(out);
      TaovMod.LOGGER.info("taov Loaded {} harbor offer group categories", this.offersByCategory.size());
   }

   public List<HarborShopOffersGroup> get(String categoryKey) {
      return this.offersByCategory.getOrDefault(categoryKey, List.of());
   }

   public Set<String> categories() {
      return this.offersByCategory.keySet();
   }

   public Map<String, List<HarborShopOffersGroup>> view() {
      return this.offersByCategory;
   }
}
