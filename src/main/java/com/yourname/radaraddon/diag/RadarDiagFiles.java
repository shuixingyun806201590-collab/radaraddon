package com.yourname.radaraddon.diag;

import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class RadarDiagFiles {

    private RadarDiagFiles() {}

    public static Path debugDir() {
        return FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("debug");
    }

    public static Path exportDir() {
        return FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("export");
    }

    public static String esc(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length() && i < 80; i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\');
            if (c == '\n' || c == '\r') continue;
            sb.append(c);
        }
        return sb.toString();
    }
}
