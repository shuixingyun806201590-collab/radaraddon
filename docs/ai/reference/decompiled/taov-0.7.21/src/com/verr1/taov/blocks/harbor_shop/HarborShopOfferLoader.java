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

public class HarborShopOfferLoader extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   private static final String FOLDER = "shop_offers";
   public static final HarborShopOfferLoader INSTANCE = new HarborShopOfferLoader();
   private Map<String, List<HarborShopOffersV1>> offersByCategory = Map.of();

   private HarborShopOfferLoader() {
      super(GSON, "shop_offers");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager manager, ProfilerFiller profiler) {
      Object2ObjectOpenHashMap<String, List<HarborShopOffersV1>> out = new Object2ObjectOpenHashMap();
      jsonMap.forEach((resLoc, json) -> {
         try {
            HarborShopOfferJson[] arr = (HarborShopOfferJson[])GSON.fromJson(json, HarborShopOfferJson[].class);
            List<HarborShopOffersV1> list = new ArrayList<>();
            if (arr != null) {
               for (HarborShopOfferJson j : arr) {
                  list.add(HarborShopOfferConverter.toOffer(j));
               }
            }

            String categoryKey = resLoc.m_135827_() + ":" + resLoc.m_135815_();
            out.put(categoryKey, Collections.unmodifiableList(list));
         } catch (Exception var9) {
            TaovMod.LOGGER.error("Failed to parse harbor offers {}: {}", resLoc, var9.toString());
         }
      });
      this.offersByCategory = Collections.unmodifiableMap(out);
      TaovMod.LOGGER.info("taov Loaded {} harbor offer categories", this.offersByCategory.size());
   }

   public List<HarborShopOffersV1> get(String categoryKey) {
      return this.offersByCategory.getOrDefault(categoryKey, List.of());
   }

   public Set<String> categories() {
      return this.offersByCategory.keySet();
   }

   public Map<String, List<HarborShopOffersV1>> view() {
      return this.offersByCategory;
   }
}
