package com.verr1.taov.foundation.tech_tree.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import com.verr1.taov.foundation.tech_tree.TechUnitJsonConfigurable;
import com.verr1.taov.index.TaovTechTypes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

public class TechTreeJsonReloadListener extends SimpleJsonResourceReloadListener {
   private static final Gson GSON = new GsonBuilder().setLenient().create();
   public static final TechTreeJsonReloadListener INSTANCE = new TechTreeJsonReloadListener();

   public TechTreeJsonReloadListener() {
      super(GSON, "tech_tree");
   }

   protected void apply(Map<ResourceLocation, JsonElement> jsonMap, ResourceManager rm, ProfilerFiller profiler) {
      Map<String, TechTree> loaded = new HashMap<>();

      for (Entry<ResourceLocation, JsonElement> e : jsonMap.entrySet()) {
         ResourceLocation loc = e.getKey();
         String treeId = loc.toString();

         try {
            JsonObject root = e.getValue().getAsJsonObject();
            List<AbstractTechUnit> units = parseUnits(treeId, root);
            loaded.put(treeId, new TechTree(treeId, units));
         } catch (Exception var11) {
            TaovMod.LOGGER.error("[TaovTechTree] Failed to load tech tree '{}': {}", new Object[]{treeId, var11.getMessage(), var11});
         }
      }

      TechTreeUnits.set(loaded);
      TaovMod.LOGGER.info("[TaovTechTree] Loaded {} tech tree(s) from data packs.", loaded.size());
   }

   private static List<AbstractTechUnit> parseUnits(String treeId, JsonObject root) {
      List<AbstractTechUnit> units = new ArrayList<>();
      if (root.has("entries") && root.get("entries").isJsonArray()) {
         for (JsonElement el : root.getAsJsonArray("entries")) {
            if (el.isJsonObject()) {
               units.add(parseOneUnit(treeId, el.getAsJsonObject()));
            }
         }
      } else if (root.has("type")) {
         units.add(parseOneUnit(treeId, root));
      }

      return units;
   }

   private static AbstractTechUnit parseOneUnit(String treeId, JsonObject obj) {
      String type = obj.get("type").getAsString();
      String name = obj.has("name") ? obj.get("name").getAsString() : "";
      int cost = obj.has("cost") ? obj.get("cost").getAsInt() : 0;
      int requiredLevel = obj.has("requiredLevel") ? obj.get("requiredLevel").getAsInt() : 0;
      TechCoordinate coord = parseCoord(obj.getAsJsonObject("coord"));
      List<TechCoordinate> prerequisites = new ArrayList<>();
      if (obj.has("prerequisites") && obj.get("prerequisites").isJsonArray()) {
         for (JsonElement el : obj.getAsJsonArray("prerequisites")) {
            prerequisites.add(parseCoord(el.getAsJsonObject()));
         }
      }

      AbstractTechUnit unit = TaovTechTypes.create(type, name, coord, cost, prerequisites, requiredLevel);
      if (obj.has("displayIcon") && obj.get("displayIcon").isJsonObject()) {
         unit.displayIcon = AbstractTechUnit.parseIconFromJson(obj.getAsJsonObject("displayIcon"));
      }

      JsonObject params = obj.has("params") ? obj.getAsJsonObject("params") : new JsonObject();
      if (unit instanceof TechUnitJsonConfigurable jc) {
         jc.loadFromJson(params);
      } else if (params.size() > 0) {
         TaovMod.LOGGER
            .warn("[TaovTechTree] Tree '{}': tech type '{}' has 'params' but does not implement TechUnitJsonConfigurable — params ignored.", treeId, type);
      }

      return unit;
   }

   private static TechCoordinate parseCoord(JsonObject obj) {
      return new TechCoordinate(obj.get("techLevel").getAsInt(), obj.get("techNumber").getAsInt());
   }
}
