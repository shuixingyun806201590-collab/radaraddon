package com.yourname.radaraddon.company.tech;

import com.google.gson.JsonParser;
import com.yourname.radaraddon.shipyard.BlueprintImportScan;
import com.yourname.radaraddon.shipyard.TaovHarborPriceLookup;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Pass the installed TAOV 0.7.21 jar as the sole argument.
 * Checks its declared shop offers, never the live port stock or server datapack overrides. */
public final class FactoryHarborAudit {
    private static final String ROOT = "data/taov_core/";
    private final Map<String, Integer> buy = new HashMap<>();
    private final Set<String> sell = new HashSet<>();
    private final Map<String, Double> rewards = new HashMap<>();
    private int offers;

    private void read(ZipFile zip) throws Exception {
        Method unit = TaovHarborPriceLookup.class.getDeclaredMethod("unitPrice", int.class, int.class);
        unit.setAccessible(true);
        for (ZipEntry file : zip.stream().filter(e -> e.getName().startsWith(ROOT+"shop_offers/")
                && e.getName().endsWith(".json")).toList()) {
            try (var in = new InputStreamReader(zip.getInputStream(file), StandardCharsets.UTF_8)) {
                for (var row : JsonParser.parseReader(in).getAsJsonArray()) {
                    var offer = row.getAsJsonObject();
                    int price = offer.get("emeraldPrice").getAsInt();
                    boolean charging = offer.get("isCharging").getAsBoolean();
                    var item = offer.getAsJsonObject(charging ? "output" : "input");
                    String id = item.get("id").getAsString();
                    int count = item.get("count").getAsInt();
                    if (price <= 0 || count <= 0 || id.equals("minecraft:air")) continue;
                    offers++;
                    if (charging) buy.merge(id, (Integer)unit.invoke(null, price, count), Math::min);
                    else sell.add(id);
                }
            }
        }
        if (offers == 0) throw new AssertionError("Missing TAOV shop offers");
        var file = zip.getEntry(ROOT+"reward_entries/normal_resources.json");
        try (var in = new InputStreamReader(zip.getInputStream(file), StandardCharsets.UTF_8)) {
            for (var row : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("entries")) {
                var reward = row.getAsJsonObject();
                var stacks = reward.getAsJsonObject("params").getAsJsonArray("stacks");
                if (stacks == null || stacks.size() != 1) continue;
                var item = stacks.get(0).getAsJsonObject();
                rewards.put(item.get("item").getAsString(), reward.get("value").getAsDouble() / item.get("count").getAsInt());
            }
        }
    }

    private void audit(String name, List<TechCatalog.Cost> inputs, int expectedFloor) {
        int floor = 0;
        double points = 0;
        var unvalued = new HashSet<String>();
        var absent = new HashSet<String>();
        for (var c : inputs) {
            String id = c.itemId();
            int value = BlueprintImportScan.hullFloorPrice(new ResourceLocation(id));
            if (value < 1) throw new AssertionError("Excluded from fallback " + id);
            floor += c.count() * value;
            if (!buy.containsKey(id)) absent.add(id);
            if (rewards.containsKey(id)) points += c.count() * rewards.get(id);
            else unvalued.add(id);
        }
        if (floor != expectedFloor || absent.size() != inputs.size())
            throw new AssertionError("Re-evaluate changed catalog or hull floor: " + name);
        System.out.printf("%s: floor %d, reward points %.1f, unvalued %s, shop not selling %d/%d ingredients%n",
                name, floor, points, unvalued, absent.size(), inputs.size());
    }

    public static void main(String[] args) throws Exception {
        var audit = new FactoryHarborAudit();
        try (var zip = new ZipFile(args[0])) {
            audit.read(zip);
        }
        audit.audit("materials / Create", HeavyRecipes.materialsInputs(true), 1600);
        audit.audit("materials / fallback", HeavyRecipes.materialsInputs(false), 1664);
        audit.audit("fuel", TechCatalog.builtinRecipes().get("fuel_supply").inputs(), 960);
        int tested = 0;
        for (var recipe : TechCatalog.builtinRecipes().values()) {
            if (HeavyRecipes.isUnit(recipe.id())) continue;
            if (audit.sell.contains(recipe.outputId()))
                throw new AssertionError("New factory buyback route: " + recipe.outputId());
            tested++;
        }
        System.out.printf("PASS %d static offers, %d physical products, no factory buyback%n", audit.offers, tested);
    }
}
