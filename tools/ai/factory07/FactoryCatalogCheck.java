package com.yourname.radaraddon.company.tech;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.yourname.radaraddon.company.tech.TechCatalog.cost;

/** Standalone JVM test. Supply the actual merged army_logistics seed for the integration checks. */
public final class FactoryCatalogCheck {
    private static final Set<String> RAW = Set.of("industrial_materials", "fuel_supply");
    private static final String CBC = "createbigcannons:autocannon_cartridge";

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static void price(Map<String, TechCatalog.Recipe> recipes, String id, int materials, int fuel, int seconds) {
        var r = recipes.get(id);
        check(r != null && r.inputs().equals(HeavyRecipes.costs(materials, fuel)) && r.seconds() == seconds, id);
    }

    private static void materials(Map<String, TechCatalog.Recipe> recipes, boolean create) {
        var m = recipes.get("industrial_materials");
        var f = recipes.get("fuel_supply");
        check(m.seconds() == 30 && f.seconds() == 30 && m.outputCount() == 1 && f.outputCount() == 1, "raw batches");
        check(m.inputs().equals(List.of(cost("minecraft:iron_ingot", 192), cost("minecraft:copper_ingot", 128),
                create ? cost("create:andesite_alloy", 64) : cost("minecraft:stone_bricks", 128),
                cost("minecraft:redstone", 64))), "industrial materials " + create);
        check(f.inputs().equals(List.of(cost("minecraft:coal", 256), cost("minecraft:iron_ingot", 64),
                cost("minecraft:gunpowder", 64), cost("minecraft:redstone", 32))), "fuel");
        for (var r : List.of(m, f)) {
            check(r.equals(TechCatalog.recipeFromNbt(TechCatalog.recipeNbt(r))), "NBT count " + r.id());
            check(r.equals(TechCatalog.recipeFromJson(TechCatalog.recipeJson(r))), "JSON count " + r.id());
        }
    }

    private static Set<String> available(WorldTechSavedData data) {
        var ids = new HashSet<String>();
        for (var r : TechCatalog.recipes(data)) if (WorldTechOps.recipeAvailable(data, r)) ids.add(r.id());
        return ids;
    }

    private static void opening() {
        // The two raw conversions work in an empty save, without completing or funding any node.
        var fresh = new WorldTechSavedData();
        check(available(fresh).equals(RAW) && fresh.nodes.isEmpty(), "only two raw recipes at T0");
        var recipes = TechCatalog.mergedRecipes(fresh);
        price(recipes, "search_radar", 4, 2, 40);
        price(recipes, "pads_launcher", 4, 2, 40);
        for (String id : List.of("radar_search", "msl_pads", "radar_airborne", "radar_sonar")) {
            var data = new WorldTechSavedData();
            var node = TechCatalog.node(data, id);
            check(node.prereqs().isEmpty() && node.extraMats().isEmpty()
                    && WorldTechOps.unlocked(data, id), "first research " + id);
            var progress = data.node(id);
            progress.chequePts = node.chequeNeed();
            progress.rpPts = node.rpNeed();
            check(available(data).equals(RAW), "incomplete " + id);
            progress.timePts = node.timeNeed();
            progress.complete = true;
            var expected = new HashSet<>(RAW);
            for (var r : recipes.values()) if (r.techId().equals(id)) expected.add(r.id());
            check(expected.contains(node.unlockRecipe()) && available(data).equals(expected), "isolated unlock " + id);
        }
        fresh.removedRecipeIds.add("fuel_supply");
        check(available(fresh).equals(Set.of("industrial_materials")), "respect explicit removal");
    }

    private static void armyGates(WorldTechSavedData data) {
        var base = Set.of("dispatch_terminal", "fob_core", "barracks_core", "airport_control",
                "cbc_autocannon", "unit_truck", "unit_ifv8", "unit_infantry");
        for (String id : List.of("ind_build", "dev_wheel", "army_fob_base")) {
            var ids = available(data);
            check(ids.containsAll(RAW) && base.stream().noneMatch(ids::contains), "before " + id);
            check(WorldTechOps.unlocked(data, id), "bootstrap " + id);
            check(TechCatalog.node(data, id).extraMats().isEmpty(), "external costs " + id);
            data.node(id).complete = true;
        }
        check(available(data).containsAll(base), "base tier");
        check(!WorldTechOps.recipeUnlocked(data,"unit_fighter")
                && !WorldTechOps.recipeUnlocked(data,"unit_n90m"), "late tiers");
        // Even a completed record cannot bypass a removed definition.
        data.removedIds.add("army_fob_base");
        var remaining = available(data);
        check(remaining.containsAll(RAW) && base.stream().noneMatch(remaining::contains), "removed gate");
        data.removedIds.clear();
        var air=TechCatalog.node(data,"army_adv_air");
        check(air.prereqs().containsAll(List.of("army_armor_heli","bmb_jdam")), "guided aviation prerequisites");
        for(String id:List.of("unit_rseji_tv","unit_rseji_kh38"))
            check(!WorldTechOps.recipeUnlocked(data,id),"early guided unlock "+id);
        data.node("army_adv_air").complete=true;
        for(String id:List.of("unit_rseji_tv","unit_rseji_kh38"))
            check(WorldTechOps.recipeUnlocked(data,id),"guided unlock "+id);
    }

    public static void main(String[] args) {
        var data = new WorldTechSavedData();
        var all = TechCatalog.builtinRecipes();
        check(all.size() == 396, "seed count " + all.size());
        var unitKeys = new HashSet<String>();
        int[] byCategory = new int[3];
        for (var r : all.values()) {
            int category = HeavyRecipes.category(r);
            byCategory[category]++;
            check(r.id().equals("cbc_autocannon") ? r.outputId().equals(CBC) : r.outputId().startsWith("radaraddon:"), "output " + r.id());
            check(r.techId().isBlank() == RAW.contains(r.id()), "gate " + r.id());
            check(TechCatalogSeed.retiredOrderOutput(r.id()) == null, "retired " + r.id());
            check(r.id().equals(TechCatalog.sanitizeId(r.id())), "unstable id " + r.id());
            if (category != 0) {
                check(!r.inputs().isEmpty() && r.inputs().get(0).itemId().equals(HeavyRecipes.MATERIALS), "missing materials");
                for (var c : r.inputs()) check(c.count() > 0 && (HeavyRecipes.MATERIALS.equals(c.itemId()) ||
                        HeavyRecipes.FUEL.equals(c.itemId())), "raw input " + r.id());
            }
            if (category == 2) {
                check(unitKeys.add(HeavyRecipes.unitKey(r.id())), "duplicate " + r.id());
                check(r.outputId().equals("radaraddon:" + r.id()), "unit label");
            }
        }
        check(byCategory[0] == 2 && byCategory[1] == 377 && byCategory[2] == 17, "categories");
        check(unitKeys.equals(Set.of("infantry", "truck", "ifv8", "n54", "n90m", "z90m", "n1000",
                "ch53", "rseji", "rseji-aa", "rseji-rk", "rseji-AGM", "rseji-tv", "rseji-kh38", "attack", "fighter", "il76")), "backend roster");
        check(HeavyRecipes.carrierEligible("fuel_supply") && HeavyRecipes.carrierEligible("unit_rseji_tv")
                && HeavyRecipes.isAir("unit_fighter") && !HeavyRecipes.carrierEligible("unit_fighter")
                && !HeavyRecipes.carrierEligible("unit_n90m") && !HeavyRecipes.isUnit("unit_fake"), "carrier");
        for(var model:List.of("infantry","ifv8","n54","n90m","z90m","n1000"))
            check(!HeavyRecipes.carrierEligible("unit_"+model)
                    && HeavyRecipes.carrierEligible("unit_"+model,true),"same-ship core required "+model);
        for(var model:List.of("truck","attack","fighter","il76","fake"))
            check(!HeavyRecipes.carrierEligible("unit_"+model,true),"carrier rejection "+model);
        price(all, "ir2_aam", 4, 2, 40);
        price(all, "arh_med_aam", 10, 5, 60);
        price(all, "arh2_aam", 12, 6, 60);
        for (String id : List.of("ir2_rack", "arh_med_rack", "arh2_rack", "ir3_rack", "arh_adv_rack", "eo_link_rack")) price(all, id, 2, 1, 30);
        price(all, "ir3_aam", 8, 4, 55);
        price(all, "arh_adv_aam", 14, 7, 65);
        price(all, "eo_link_agm", 10, 5, 60);
        price(all, "eo_link_quad", 6, 3, 50);
        price(all, "aesa", 16, 8, 75);
        price(all, "dispatch_terminal", 4, 2, 40);
        price(all, "barracks_core", 12, 6, 60);
        price(all, "airport_control", 12, 6, 60);
        price(all, "cbc_autocannon", 1, 1, 30);
        var ammo = all.get("cbc_autocannon");
        check(ammo.outputCount() == 64 && ammo.equals(TechCatalog.recipeFromNbt(TechCatalog.recipeNbt(ammo)))
                && ammo.equals(TechCatalog.recipeFromJson(TechCatalog.recipeJson(ammo))), "CBC batch and codec");
        price(all, "fob_core", 24, 12, 90);
        for (String id : List.of("dev_naval_4", "dev_naval_6", "dev_ocean_2")) price(all, id, 32, 16, 120);
        price(all, "unit_infantry", 6, 3, 90);
        price(all, "unit_ifv8", 16, 8, 180);
        price(all, "unit_n90m", 28, 16, 240);
        price(all, "unit_rseji", 44, 26, 300);
        for(var key:List.of("rseji-tv","rseji-kh38")) {
            String id="unit_"+key.replace('-','_');
            price(all,id,44,26,300);
            var r=all.get(id);
            check("army_adv_air".equals(r.techId()) && HeavyRecipes.isAir(id)
                    && HeavyRecipes.carrierEligible(id) && key.equals(HeavyRecipes.unitKey(id)), "guided loadout "+id);
            check(r.equals(TechCatalog.recipeFromNbt(TechCatalog.recipeNbt(r)))
                    && r.equals(TechCatalog.recipeFromJson(TechCatalog.recipeJson(r))),"guided order codec "+id);
        }
        check(all.get("unit_rseji_tv").name().contains("长钉")
                && all.get("unit_rseji_kh38").name().contains("KH-38MT"),"distinct guided labels");
        check(all.get("dev_tactical_6").outputId().equals("radaraddon:kh38mt")
                && all.get("dev_tactical_2").outputId().equals("radaraddon:kh38mt_rack"),"physical KH round and rack");
        price(all, "unit_fighter", 56, 36, 360);
        boolean army = TechCatalog.isBuiltin("army_fob_base");
        if (army) armyGates(data);
        else check(TechCatalog.mergedRecipes(data).size() == 374, "missing army gate");
        // An item registry deliberately containing no virtual units, both with and without Create.
        for (boolean create : List.of(false,true)) {
            TechCatalog.bindItems(id -> !id.startsWith("radaraddon:unit_") && !id.equals("radaraddon:missing")
                    && (create || !id.equals("create:andesite_alloy")));
            materials(all, create);
            opening();
            check(TechCatalog.mergedRecipes(data).size() == (army ? 396 : 374), "after binding");
        }
        var aesa = all.get("aesa");
        data.recipeOverlays.put("aesa", TechCatalog.withRecipeInputs(aesa,List.of(cost("minecraft:diamond",1))));
        var input = HeavyRecipes.costs(4, 2);
        for (String key : List.of("missing", "weapon_hardpoint_placeholder", "unit_fake", "quad_modular_cluster", "kg240_bomb")) {
            data.recipeOverlays.put(key, new TechCatalog.Recipe(key,key,"ind_build",input,"radaraddon:"+key,1,40));
        }
        data.recipeOverlays.put("fake", new TechCatalog.Recipe("fake","fake","ind_build",input,aesa.outputId(),1,40));
        data.recipeOverlays.put("new", new TechCatalog.Recipe("new","new","ind_build",input,"radaraddon:new",1,40));
        data.recipeOverlays.put("cheap", new TechCatalog.Recipe("cheap","cheap","ind_build",
                List.of(cost("minecraft:iron_ingot",1)), "radaraddon:cheap",1,40));
        for (int i=0; i<2; i++) {
            var merged = TechCatalog.mergedRecipes(data);
            check(merged.size() == (army ? 397 : 375) && merged.containsKey("new"), "overlay policy");
            price(merged, "aesa", 16, 8, 75);
        }
        // A pre-existing unknown output must disappear at load, even with an old override.
        data.recipeOverlays.put(ammo.id(), ammo);
        TechCatalog.bindItems(id -> !id.equals(CBC) && !id.equals(aesa.outputId()) && !id.equals("radaraddon:missing"));
        check(!all.containsKey(ammo.id()) && TechCatalog.recipe(data, ammo.id()) == null, "no CBC installed");
        check(!all.containsKey("aesa") && TechCatalog.recipe(data, "aesa") == null, "registry removal");
        System.out.println("PASS production catalogue 2/377/17, T0, independent research, T1, CBC, registry, NBT, JSON, carrier and overlays. Army nodes=" + army);
    }
}
