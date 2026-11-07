package com.yourname.radaraddon.gps;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** The GPS cache key shared by an integrated server's recorder and its local client. */
public final class GpsWorldProfile {
    private GpsWorldProfile() {}

    public static String singleplayer(Path worldRoot) {
        Path root = worldRoot.toAbsolutePath().normalize();
        String folder = root.getFileName() == null ? "world" : root.getFileName().toString();
        if (folder.length() > 64) folder = folder.substring(0, 64);
        UUID identity = UUID.nameUUIDFromBytes(root.toString().getBytes(StandardCharsets.UTF_8));
        return safe("singleplayer_" + folder + "_" + identity);
    }

    public static String safe(String value) {
        StringBuilder key = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            key.append(Character.isLetterOrDigit(c) || c == '_' || c == '-' ? c : '_');
        }
        return key.isEmpty() ? "world" : key.toString();
    }

    /** Preserve existing vanilla caches. Custom names hash the complete resource location,
     * including namespace and slashes. Old lossy custom directories have no unique owner. */
    public static String dimension(String resource) {
        return switch(resource) {
            case "minecraft:overworld","minecraft:the_nether","minecraft:the_end" -> safe(resource);
            default -> {
                try {
                    byte[] digest=MessageDigest.getInstance("SHA-256").digest(resource.getBytes(StandardCharsets.UTF_8));
                    yield "dim-"+HexFormat.of().formatHex(digest);
                } catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
            }
        };
    }
}
