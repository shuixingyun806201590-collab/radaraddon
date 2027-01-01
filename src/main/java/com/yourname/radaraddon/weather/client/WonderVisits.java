package com.yourname.radaraddon.weather.client;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;

/** Client-only discovery ledger. Single writer, fixed eight bytes per save.
 * A second visit while writing merges into a bit mask, never a task queue. */
final class WonderVisits {
    private Path file;
    private long seen;
    private CompletableFuture<Long> load;
    private CompletableFuture<Void> save;
    private boolean dirty;

    static long read(Path file) {
        if (!Files.isRegularFile(file)) return 0;
        try (var in = new java.io.DataInputStream(Files.newInputStream(file))) {
            return in.readLong();
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Cannot read local wonder visits {}", file, ex);
            return 0;
        }
    }

    static void write(Path file, long seen) {
        Path temp = file.resolveSibling(file.getFileName() + ".new");
        try {
            Files.createDirectories(file.getParent());
            Files.write(temp,ByteBuffer.allocate(8).putLong(seen).array());
            try {
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            LogUtils.getLogger().warn("Cannot save local wonder visits {}", file, ex);
        }
    }

    void open(Path root, long fingerprint) {
        close();
        Path path = root.resolve("radaraddon/wonder-visits").resolve(Long.toUnsignedString(fingerprint,16)+".bin");
        file = path;
        load = CompletableFuture.supplyAsync(() -> read(path));
    }

    boolean ready() {
        if (file == null) return false;
        if (load != null) {
            if (!load.isDone()) return false;
            seen = load.join();
            load = null;
        }
        if (dirty && (save == null || save.isDone())) flush();
        return true;
    }

    long seen() { return seen; }
    void mark(int id) {
        seen |= 1L << id;
        dirty = true;
        if (save == null || save.isDone()) flush();
    }

    private void flush() {
        Path path = file;
        long bits = seen;
        dirty = false;
        save = CompletableFuture.runAsync(() -> write(path,bits));
    }

    void close() {
        // Logout is the only barrier. The render and tick paths never wait for disk.
        if (save != null) save.join();
        if (dirty) write(file,seen);
        seen = 0;
        dirty = false;
        file = null;
        load = null;
        save = null;
    }
}
