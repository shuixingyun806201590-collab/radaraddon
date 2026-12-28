package com.yourname.radaraddon.company.tech;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static com.yourname.radaraddon.company.tech.TechCatalog.cost;
import static com.yourname.radaraddon.company.tech.TechCatalog.recipe;

/** Shared production catalogue. Unit output IDs are wire labels, never items or spawn eggs. */
public final class HeavyRecipes {
    public static final String MATERIALS = "radaraddon:industrial_materials";
    public static final String FUEL = "radaraddon:fuel_supply";
    private static final String ALLOY = "create:andesite_alloy";
    private static final String BASE = "army_fob_base", ARMOR = "army_armor_heli", AIR = "army_adv_air";

    private record Unit(String key, String label, String tech, boolean air, int materials, int fuel, int seconds) {}
    private static final Map<String, Unit> UNITS = new LinkedHashMap<>();

    static {
        // Canonical backend keys, including case-sensitive variants. Saved recipe IDs use only [a-z0-9_].
        unit("infantry", "步兵班组", BASE, false, 6, 3, 90);
        unit("truck", "运输卡车", BASE, false, 16, 8, 180);
        unit("ifv8", "IFV8 步兵战车", BASE, false, 16, 8, 180);
        unit("n54", "N54 主战坦克", ARMOR, false, 28, 16, 240);
        unit("n90m", "N90M 主战坦克", ARMOR, false, 28, 16, 240);
        unit("z90m", "Z90M 主战坦克", ARMOR, false, 28, 16, 240);
        unit("n1000", "N1000 主战坦克", ARMOR, false, 28, 16, 240);
        unit("ch53", "CH-53 运输直升机", ARMOR, true, 44, 26, 240);
        unit("rseji", "武装直升机 · 机炮", ARMOR, true, 44, 26, 300);
        unit("rseji-rk", "武装直升机 · 火箭", ARMOR, true, 44, 26, 300);
        unit("rseji-AGM", "武装直升机 · 反装甲", AIR, true, 44, 26, 300);
        unit("rseji-aa", "武装直升机 · 防空", AIR, true, 44, 26, 300);
        // One rseji hull, two different primary loadouts. Never repurpose a saved Spike order.
        unit("rseji-tv", "武装直升机 · 长钉电视制导", AIR, true, 44, 26, 300);
        unit("rseji-kh38", "武装直升机 · KH-38MT", AIR, true, 44, 26, 300);
        unit("attack", "对地攻击机", AIR, true, 56, 36, 360);
        unit("fighter", "重型战斗机", AIR, true, 56, 36, 360);
        unit("il76", "IL-76 大型运输机", AIR, true, 56, 36, 360);
    }

    private HeavyRecipes() {}

    private static void unit(String key, String label, String tech, boolean air, int materials, int fuel, int seconds) {
        String id = "unit_" + key.toLowerCase(java.util.Locale.ROOT).replace('-', '_');
        UNITS.put(id, new Unit(key, label, tech, air, materials, fuel, seconds));
    }

    public static int category(TechCatalog.Recipe r) {
        return r == null ? 1 : category(r.id());
    }

    public static int category(String id) {
        if ("industrial_materials".equals(id) || "fuel_supply".equals(id)) return 0;
        return isUnit(id) ? 2 : 1;
    }

    /** Only an explicitly selected rear base receives cargo. Never treat a
     * user-defined recipe key as a blueprint or an ammunition item. */
    public static String strategicProduct(String id, String output) {
        if (isUnit(id)) return unitKey(id);
        if (category(id) == 0) return id;
        return com.yourname.radaraddon.logistics.SupplyRules.ammunition(output) ? output : "";
    }

    public static boolean isUnit(String id) {
        return UNITS.containsKey(id);
    }

    public static boolean isAir(String id) {
        Unit u = UNITS.get(id);
        return u != null && u.air();
    }

    public static String unitKey(String id) {
        Unit u = UNITS.get(id);
        return u == null ? "" : u.key();
    }

    /** Callers without a live barracks proof can only select deck aircraft and supplies. */
    public static boolean carrierEligible(String id) {
        return carrierEligible(id,false);
    }

    public static boolean carrierEligible(String id,boolean barracks) {
        return category(id) == 0 || com.yourname.radaraddon.logistics.SupplyRules.carrierAllows(unitKey(id),barracks);
    }

    static List<TechCatalog.Cost> costs(int materials, int fuel) {
        return fuel == 0 ? List.of(cost(MATERIALS, materials))
                : List.of(cost(MATERIALS, materials), cost(FUEL, fuel));
    }

    static List<TechCatalog.Cost> materialsInputs(boolean alloy) {
        return List.of(cost("minecraft:iron_ingot", 192), cost("minecraft:copper_ingot", 128),
                alloy ? cost(ALLOY, 64) : cost("minecraft:stone_bricks", 128), cost("minecraft:redstone", 64));
    }

    static void install() {
        // Both raw conversions must be available before the first research investment.
        recipe("industrial_materials", "工业建材", "", materialsInputs(false), MATERIALS, 1, 30);
        recipe("fuel_supply", "燃料补给", "", List.of(cost("minecraft:coal", 256),
                cost("minecraft:iron_ingot", 64), cost("minecraft:gunpowder", 64),
                cost("minecraft:redstone", 32)), FUEL, 1, 30);
        recipe("dispatch_terminal", "物流一体出货终端", BASE, costs(4, 2),
                "radaraddon:logistics_dispatch_terminal", 1, 40);
        recipe("barracks_core", "军营核心", BASE, costs(12, 6), "radaraddon:barracks_core", 1, 60);
        recipe("airport_control", "机场控制端", BASE, costs(12, 6), "radaraddon:airport_control", 1, 60);
        recipe("fob_core", "前线 FOB 核心", BASE, costs(24, 12), "radaraddon:fob_core", 1, 90);
        recipe("cbc_autocannon", "CBC 机炮弹", BASE, costs(1, 1), "createbigcannons:autocannon_cartridge", 64, 30);
        UNITS.forEach((id, u) -> recipe(id, u.label(), u.tech(), costs(u.materials(), u.fuel()),
                "radaraddon:" + id, 1, u.seconds()));
    }

    /** Run only after all mods register their items. Existing orders retain their recorded costs. */
    static void bindMaterials(Map<String, TechCatalog.Recipe> recipes, Predicate<String> registered) {
        recipes.computeIfPresent("industrial_materials", (id, r) ->
                TechCatalog.withRecipeInputs(r, materialsInputs(registered.test(ALLOY))));
    }
}
