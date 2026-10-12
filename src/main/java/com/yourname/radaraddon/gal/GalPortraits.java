package com.yourname.radaraddon.gal;

import net.minecraft.resources.ResourceLocation;

public final class GalPortraits {

    public static final String[] IDS = {
            "idle", "idle_pout", "talk_pout", "brow_open", "smile",
            "wonder", "gentle", "wry", "smirk", "dislike",
            "shade_sneer", "shade_touch_sneer", "shade_touch_pout", "shade_yandere"
    };

    public static final int TEX_W = 1200;
    public static final int TEX_H = 1600;

    private GalPortraits() {}

    public static String sanitize(String id) {
        if (id == null || id.isBlank()) return "idle";
        String s = id.trim().toLowerCase();
        for (String k : IDS) {
            if (k.equals(s)) return k;
        }
        return "idle";
    }

    public static ResourceLocation tex(String id) {
        return new ResourceLocation("radaraddon", "textures/gui/gal/broker_" + sanitize(id) + ".png");
    }

    public static String label(String id) {
        return switch (sanitize(id)) {
            case "idle_pout" -> "正常嘟嘴";
            case "talk_pout" -> "张口嘟嘴";
            case "brow_open" -> "弯眉张嘴";
            case "smile" -> "抱胸微笑";
            case "wonder" -> "抱胸疑问";
            case "gentle" -> "闭眼微笑";
            case "wry" -> "斜嘴";
            case "smirk" -> "皱眉闭眼笑";
            case "dislike" -> "嫌弃";
            case "shade_sneer" -> "黑脸耻笑";
            case "shade_touch_sneer" -> "黑脸摸脸耻笑";
            case "shade_touch_pout" -> "黑脸摸脸撇嘴";
            case "shade_yandere" -> "黑脸病娇";
            default -> "正常";
        };
    }
}
