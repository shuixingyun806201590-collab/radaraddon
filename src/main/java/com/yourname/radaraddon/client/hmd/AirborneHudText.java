package com.yourname.radaraddon.client.hmd;

import net.minecraft.client.resources.language.I18n;

/** Localizes presentation only. Observation and launch decisions stay with their existing owners. */
public final class AirborneHudText {
    private static final String PREFIX = "gui.radaraddon.airborne.hud.";

    private AirborneHudText() {}

    public static String text(String suffix, Object... args) {
        return I18n.get(PREFIX + suffix, args);
    }

    public static String view(int rejection) {
        return text(switch (rejection) {
            case 1 -> "view.reduced";
            case 2 -> "view.minimal";
            default -> "view.combat";
        });
    }

    /** Translate the existing adapter's label; never infer tracking from selection or primary IDs. */
    public static String contact(String raw) {
        if (raw == null || raw.isEmpty()) return text("state.no_contact");
        String key = switch (raw) {
            case "NO CONTACT" -> "no_contact";
            case "SEARCH" -> "search";
            case "IFF" -> "friend";
            case "EO" -> "eo";
            case "HMS LOK" -> "hms_lock";
            case "HMS LOST" -> "hms_lost";
            case "CAND" -> "candidate";
            case "TRACK" -> "tracking";
            case "STALE" -> "stale";
            case "WEAK" -> "weak";
            case "JAM" -> "jam";
            case "COAST" -> "coast";
            case "MEM" -> "memory";
            case "LOST" -> "lost";
            case "JAM COAST" -> "jam_coast";
            case "JAM MEM" -> "jam_memory";
            default -> null;
        };
        if (key != null) return text("state." + key);
        if (raw.startsWith("ACQ ")) return text("state.acquiring", raw.substring(4));
        // The adapter can combine motion degradation and a server acquisition state.
        // Preserve both, including the original server-derived acquisition progress.
        if (raw.startsWith("JAM COAST "))
            return text("state.jam_coast") + " · " + contact(raw.substring(10));
        if (raw.startsWith("JAM "))
            return text("state.jam") + " · " + contact(raw.substring(4));
        if (raw.startsWith("WEAK "))
            return text("state.weak") + " · " + contact(raw.substring(5));
        if (raw.startsWith("COAST "))
            return text("state.coast") + " · " + contact(raw.substring(6));
        // Future adapter labels remain visible instead of being promoted to a known state.
        return raw;
    }
}
