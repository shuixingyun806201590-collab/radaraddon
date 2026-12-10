package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.sensor.RadarTargetClass;

/** Local presentation preference. Never reads world/ships or changes RF detection and weapon permissions. */
public final class HudTargetFilter {
    private HudTargetFilter() {}
    public static int domain() { int v = HudLayoutPrefs.get().targetDomainFilter; return v >= 0 && v <= 2 ? v : 0; }
    public static int size() { int v = HudLayoutPrefs.get().targetSizeFilter; return v >= 0 && v <= 3 ? v : 0; }
    public static boolean matches(AirborneRadarTarget target) {
        return target != null && RadarTargetClass.matches(domain(), size(), target.targetDomain, target.sizeClass);
    }
    public static boolean active() { return domain() != 0 || size() != 0; }
    public static String domainLabel() { return switch (domain()) { case 1 -> "地面"; case 2 -> "空中"; default -> "全部类型"; }; }
    public static String sizeLabel() { return switch (size()) { case 1 -> "小型"; case 2 -> "中型"; case 3 -> "大型"; default -> "全部尺寸"; }; }
    public static void cycleDomain() { HudLayoutPrefs.get().targetDomainFilter = (domain() + 1) % 3; HudLayoutPrefs.save(); }
    /** All -> large -> medium -> small -> all. */
    public static void cycleSize() { HudLayoutPrefs.get().targetSizeFilter = (size() + 3) % 4; HudLayoutPrefs.save(); }
    public static void reset() { HudLayoutPrefs.get().targetDomainFilter = 0; HudLayoutPrefs.get().targetSizeFilter = 0; HudLayoutPrefs.save(); }
}
