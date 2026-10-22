package com.yourname.radaraddon.diag.hitch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which mod a stack sample belongs to, and readable frame names. */
final class HitchFrames {
    private HitchFrames() {}

    private static final String[][] KNOWN = {
            {"com.yourname.radaraddon.diag.hitch.", "掉帧侦测自身（/hitch）"},
            {"com.yourname.radaraddon.", "本模组 radaraddon"},
            {"org.valkyrienskies.", "Valkyrien Skies"},
            {"com.simibubi.create.", "Create"},
            {"rbasamoyai.createbigcannons.", "Create Big Cannons"},
            {"me.jellysquid.mods.sodium.", "Embeddium"},
            {"org.embeddedt.embeddium.", "Embeddium"},
            {"net.coderbot.", "Oculus/Iris"},
            {"net.irisshaders.", "Oculus/Iris"},
            {"com.seibel.distanthorizons.", "Distant Horizons"},
            {"loaderCommon.forge.com.seibel.distanthorizons.", "Distant Horizons"},
            {"com.verr1.taov.", "TAOV"},
            {"com.verr1.controlcraft.", "ControlCraft"},
            {"dev.engine_room.flywheel.", "Flywheel"},
            {"com.jozufozu.flywheel.", "Flywheel"},
    };
    /** Engine and library frames: never the owner of a sample (the mod that called into them is). */
    private static final String[] ENGINE = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.", "kotlin.", "scala.", "com.google.", "it.unimi.", "org.apache.", "io.netty.",
            "net.minecraft.", "com.mojang.", "net.minecraftforge.", "cpw.", "org.spongepowered.", "org.lwjgl.", "org.joml.",
            "com.llamalad7.", "oshi.", "org.slf4j."
    };
    /** Mixin handler merged into an engine class: handler$abc000$modid$method. */
    private static final Pattern MIXIN = Pattern.compile("^(?:handler|redirect|modify\\w*|wrapOperation|wrapWithCondition|localvar|lambda\\$\\w+)\\$\\w+\\$(\\w+)\\$");

    static String modOf(StackTraceElement f) {
        String c = f.getClassName();
        Matcher m = MIXIN.matcher(f.getMethodName());
        if (m.find()) return label(m.group(1));
        for (String[] k : KNOWN) if (c.startsWith(k[0])) return k[1];
        for (String e : ENGINE) if (c.startsWith(e)) return null;
        String[] p = c.split("\\.");
        return p.length >= 3 ? p[0] + "." + p[1] + "." + p[2] : c;
    }

    private static String label(String modid) {
        return switch (modid) {
            case "radaraddon" -> "本模组 radaraddon";
            case "valkyrienskies", "vs_core" -> "Valkyrien Skies";
            case "create" -> "Create";
            case "createbigcannons" -> "Create Big Cannons";
            case "embeddium", "sodium" -> "Embeddium";
            case "oculus", "iris" -> "Oculus/Iris";
            case "distanthorizons" -> "Distant Horizons";
            default -> modid;
        };
    }

    /** Owner of a sample: the frame nearest the top that is not engine code; GPU wait / engine when there is none. */
    static String owner(StackTraceElement[] st) {
        boolean gl = false;
        for (StackTraceElement f : st) {
            String m = modOf(f);
            if (m != null) return m;
            if (f.getClassName().startsWith("org.lwjgl.")) gl = true;
        }
        return gl ? "显卡/驱动等待（LWJGL）" : "Minecraft/Forge 本体";
    }

    /** Outermost frame of the owning mod (where its code was entered). */
    static String entry(StackTraceElement[] st, String owner) {
        for (int i = st.length - 1; i >= 0; i--) if (owner.equals(modOf(st[i]))) return name(st[i]);
        return st.length > 0 ? name(st[0]) : "?";
    }

    static String name(StackTraceElement f) {
        String c = f.getClassName();
        int dot = c.lastIndexOf('.');
        return (dot >= 0 ? c.substring(dot + 1) : c) + "." + f.getMethodName();
    }
}
