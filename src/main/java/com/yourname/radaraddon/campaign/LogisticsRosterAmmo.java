package com.yourname.radaraddon.campaign;

import java.util.Map;

/** Full replacement kits, not abstract damage points. One loaded CBC breech per barrel,
 * one box per HMG, one heavy RCWS box plus the IFV's four reserve boxes, and all hardpoints. */
final class LogisticsRosterAmmo {
    private static final String BOX = "radaraddon:ammobox_1", HEAT = "radaraddon:antitankmissile_2",
            APS = "radaraddon:ap_sammo", LINE = "radaraddon:ur77_line_charge",
            SHOT = "createbigcannons:ap_shot", CHARGE = "createbigcannons:big_cartridge";

    private LogisticsRosterAmmo() {}

    static Map<String,Integer> loadout(String model) {
        return switch (model) {
            case "infantry", "squad" -> Map.of("radaraddon:machinegun_normal_ammunition", 5);
            case "ifv8" -> Map.of(BOX, 5, HEAT, 8);
            case "n54" -> Map.of(SHOT, 1, CHARGE, 1, BOX, 1);
            case "n90m" -> Map.of(SHOT, 1, CHARGE, 1, BOX, 1, APS, 4);
            case "z90m" -> Map.of(BOX, 1, HEAT, 8, APS, 4, LINE, 2);
            case "n1000" -> Map.of(SHOT, 4, CHARGE, 4, BOX, 2);
            default -> Map.of(); // unarmed truck
        };
    }
}
