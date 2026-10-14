package com.yourname.radaraddon.deadlystrike.v2;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.UUID;

/**
 * Asset ownership beside the catalog. Kept separate so the asset codec and catalog format stay unchanged.
 * Assets saved before this file existed are unowned: readable as before, writable only from the ship whose
 * id they carry, and claimed by that first writer. No Minecraft types: callers pass the player's UUID and
 * whether they are an operator.
 */
public final class DsAssetOwners {
    private static final Object LOCK = new Object();
    private static final String FILE = "owners.properties";

    private DsAssetOwners() {}

    public static String owner(Path root, String assetId) throws IOException {
        if (assetId == null || assetId.isBlank()) return null;
        synchronized (LOCK) { return read(root).getProperty(key(assetId)); }
    }

    /** List/load/export/spawn/pay. */
    public static boolean mayRead(Path root, String assetId, String player, boolean operator) throws IOException {
        if (player == null || player.isBlank()) return false;
        if (operator) return true;
        String owner = owner(root, assetId);
        return owner == null || owner.equals(player);
    }

    /** Save over an id. Loading another player's plan sets the draft's stored id; that must not let a save replace it. */
    public static boolean mayWrite(Path root, String assetId, boolean exists, String player, boolean operator, long ship)
            throws IOException {
        if (player == null || player.isBlank() || assetId == null || assetId.isBlank()) return false;
        String owner = owner(root, assetId);
        if (owner != null) return owner.equals(player) || operator;
        if (!exists) return true;
        // Legacy ids are "<name>_<ship>"; the caller has already checked access to that ship.
        return ship > 0L && assetId.endsWith("_" + ship) || operator;
    }

    /** Record the owner if none is recorded. Returns false only on IO failure. */
    public static boolean claim(Path root, String assetId, UUID player) {
        if (assetId == null || assetId.isBlank() || player == null) return false;
        synchronized (LOCK) {
            try {
                Properties owners = read(root);
                if (owners.getProperty(key(assetId)) != null) return true;
                owners.setProperty(key(assetId), player.toString());
                Files.createDirectories(root);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                owners.store(bytes, "DS asset owners v1");
                Path tmp = root.resolve(FILE + ".tmp");
                Files.write(tmp, bytes.toByteArray());
                Files.move(tmp, root.resolve(FILE), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException ex) {
                return false;
            }
        }
    }

    private static Properties read(Path root) throws IOException {
        Properties owners = new Properties();
        Path path = root.resolve(FILE);
        if (Files.exists(path)) try (InputStream in = Files.newInputStream(path)) { owners.load(in); }
        return owners;
    }

    private static String key(String assetId) { return "owner." + DsAssetCodec.hash(assetId); }
}
