package com.yourname.radaraddon.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 整合包 AI 示意图目录（文件名 = SchematicKey.getFullName()）。
 * 运行时优先用 TAOV 已加载列表，缺省回退本表。
 */
public final class ArenaAiCatalog {

    /** 整合包自带 taov_core / taov 示意图（不含扩展） */
    public static final List<String> BUNDLED = List.of(
            "taov_core-admiral_cainiao",
            "taov_core-admiral_lauda",
            "taov_core-affinity",
            "taov_core-archer",
            "taov_core-atlas",
            "taov_core-aubergine",
            "taov_core-auriferous",
            "taov_core-aurora",
            "taov_core-axiom",
            "taov_core-badluck",
            "taov_core-beast",
            "taov_core-best",
            "taov_core-circo",
            "taov_core-cogwheel",
            "taov_core-comparable",
            "taov_core-decisive",
            "taov_core-defender",
            "taov_core-dragonfly_heb",
            "taov_core-dragonfly_her",
            "taov_core-dragonfly_t",
            "taov_core-envelope",
            "taov_core-era",
            "taov_core-erosion",
            "taov_core-fair",
            "taov_core-firestreak",
            "taov_core-flamingo",
            "taov_core-focus",
            "taov_core-forgotten",
            "taov_core-fracture",
            "taov_core-fury",
            "taov_core-ghast_heb",
            "taov_core-ghast_her",
            "taov_core-goliah",
            "taov_core-hurrycane",
            "taov_core-idea",
            "taov_core-illagia",
            "taov_core-industrial",
            "taov_core-knockback",
            "taov_core-lapis",
            "taov_core-luckystar",
            "taov_core-maxmere",
            "taov_core-metropolis",
            "taov_core-midshipman_cainiao",
            "taov_core-monoceros",
            "taov_core-mount_lion",
            "taov_core-nebula",
            "taov_core-nightstar",
            "taov_core-nomads_apher",
            "taov_core-nomads_aphetoss",
            "taov_core-nomads_her",
            "taov_core-nomads_hetoss",
            "taov_core-norma",
            "taov_core-orange",
            "taov_core-parasitic",
            "taov_core-pegasus",
            "taov_core-perseus",
            "taov_core-pierce",
            "taov_core-polestar",
            "taov_core-poppy",
            "taov_core-prismarine",
            "taov_core-pyxis",
            "taov_core-ranger",
            "taov_core-reign",
            "taov_core-revive",
            "taov_core-riverin",
            "taov_core-riverstream",
            "taov_core-roselia",
            "taov_core-rust",
            "taov_core-sailorstar",
            "taov_core-scarlet",
            "taov_core-scavenger",
            "taov_core-seagull_b",
            "taov_core-seagull_r",
            "taov_core-seagull_t",
            "taov_core-slowness",
            "taov_core-sparrow",
            "taov_core-sparrow_apheb",
            "taov_core-sparrow_b",
            "taov_core-sparrow_db",
            "taov_core-sparrow_r",
            "taov_core-strength",
            "taov_core-swallow_apheb",
            "taov_core-swallow_c",
            "taov_core-swallow_heb",
            "taov_core-swallow_r",
            "taov_core-swallow_t",
            "taov_core-taurus",
            "taov_core-thunder",
            "taov_core-thunderattack",
            "taov_core-thunderstruck",
            "taov_core-timid",
            "taov_core-trading_isle",
            "taov_core-tropical_fish",
            "taov_core-versatile",
            "taov_core-vulpecula",
            "taov_core-whitewaves",
            "taov_core-woodpecker",
            "taov-blank"
    );

    private ArenaAiCatalog() {}

    public static String displayName(String fullKey) {
        if (fullKey == null || fullKey.isBlank()) return "?";
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(fullKey)) {
            return com.yourname.radaraddon.arena.ai.PvpAiCatalog.displayName(fullKey);
        }
        int dash = fullKey.indexOf('-');
        String name = dash >= 0 ? fullKey.substring(dash + 1) : fullKey;
        return name.replace('_', ' ');
    }

    public static String[] splitKey(String fullKey) {
        if (fullKey == null) return new String[]{"", ""};
        if (fullKey.startsWith("taov_core-")) {
            return new String[]{"taov_core", fullKey.substring("taov_core-".length())};
        }
        int dash = fullKey.indexOf('-');
        if (dash <= 0) return new String[]{fullKey, fullKey};
        return new String[]{fullKey.substring(0, dash), fullKey.substring(dash + 1)};
    }

    /** 合并运行时已加载 + 内置目录 + 原生 PVP AI，去重排序 */
    public static List<String> mergeLoaded(List<String> loaded) {
        Set<String> set = new LinkedHashSet<>();
        // 原生 AI 置顶，方便无 TAOV 包选用
        set.addAll(com.yourname.radaraddon.arena.ai.PvpAiCatalog.ALL);
        if (loaded != null) {
            for (String k : loaded) {
                if (k != null && !k.isBlank()) set.add(k.trim());
            }
        }
        set.addAll(BUNDLED);
        List<String> out = new ArrayList<>(set);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return Collections.unmodifiableList(out);
    }

    public static boolean isKnown(String fullKey) {
        if (fullKey == null || fullKey.isBlank()) return false;
        String k = fullKey.trim().toLowerCase(Locale.ROOT);
        if (com.yourname.radaraddon.arena.ai.PvpAiCatalog.isNative(k)) {
            return com.yourname.radaraddon.arena.ai.PvpAiCatalog.ALL.stream()
                    .anyMatch(x -> x.equalsIgnoreCase(k));
        }
        for (String b : BUNDLED) {
            if (b.equalsIgnoreCase(k)) return true;
        }
        return k.startsWith("taov_core-") || k.startsWith("taov-");
    }
}
