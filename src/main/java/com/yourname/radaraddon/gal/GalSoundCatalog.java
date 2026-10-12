package com.yourname.radaraddon.gal;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 客户端：游戏已注册音效目录，给 GAL 编辑器点选。 */
public final class GalSoundCatalog {

    public static final String[] FAVORITES = {
            "minecraft:entity.experience_orb.pickup",
            "minecraft:ui.button.click",
            "minecraft:block.note_block.pling",
            "minecraft:entity.player.levelup",
            "minecraft:item.book.page_turn",
            "minecraft:entity.villager.ambient",
            "minecraft:entity.villager.yes",
            "minecraft:entity.villager.no",
            "minecraft:block.amethyst_block.chime",
            "minecraft:entity.ender_eye.launch",
            "minecraft:block.beacon.activate",
            "minecraft:entity.illusioner.cast_spell"
    };

    private static List<String> cached;

    private GalSoundCatalog() {}

    public static List<String> all() {
        if (cached != null) return cached;
        List<String> out = new ArrayList<>();
        try {
            for (SoundEvent ev : ForgeRegistries.SOUND_EVENTS) {
                ResourceLocation k = ForgeRegistries.SOUND_EVENTS.getKey(ev);
                if (k != null) out.add(k.toString());
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out);
        cached = List.copyOf(out);
        return cached;
    }

    public static List<String> filter(String query, int limit) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (q.isEmpty()) {
            for (String f : FAVORITES) {
                if (all().contains(f)) out.add(f);
            }
        }
        for (String id : all()) {
            if (out.size() >= limit) break;
            if (!q.isEmpty() && !id.toLowerCase(Locale.ROOT).contains(q)) continue;
            if (!out.contains(id)) out.add(id);
        }
        return out;
    }
}
