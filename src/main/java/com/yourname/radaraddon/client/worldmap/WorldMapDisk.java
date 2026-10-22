package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.Minecraft;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * 世界图磁盘：{@code radaraddon/worldmap/<world>/<dim>/l{n}_x_z.bin}，无洞穴层。
 * Writes run on one background thread: compressing and writing six tiles every 4 s on the client thread was 53 % of the
 * slow frames in the /hitch report of 10-22. The client thread only copies the pixels; a tile read back before its write
 * finished comes from that copy.
 */
final class WorldMapDisk {
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radaraddon-worldmap-io");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final java.util.concurrent.ConcurrentHashMap<Path, WorldMapSaveJob> PENDING = new java.util.concurrent.ConcurrentHashMap<>();

    private static final int MAGIC = 0x5241574D;
    private static final int VERSION = 7;

    private WorldMapDisk() {}

    static Path dir(String worldKey, String dimKey) {
        Path root = Minecraft.getInstance().gameDirectory.toPath()
                .resolve("radaraddon").resolve("worldmap")
                .resolve(safe(worldKey)).resolve(safe(dimKey));
        try {
            Files.createDirectories(root);
        } catch (IOException ignored) {
        }
        return root;
    }

    static Path file(Path dir, int lod, int rx, int rz) {
        return dir.resolve("l" + lod + "_" + rx + "_" + rz + ".bin");
    }

    static boolean exists(Path dir, int lod, int rx, int rz) {
        if (dir == null) return false;
        Path f = file(dir, lod, rx, rz);
        return PENDING.containsKey(f) || Files.isRegularFile(f);
    }

    static WorldMapTile load(Path dir, int lod, int rx, int rz) {
        Path f = file(dir, lod, rx, rz);
        WorldMapSaveJob queued = PENDING.get(f);
        if (queued != null) {   // not on disk yet: the copy is newer than the file
            WorldMapTile t = new WorldMapTile(lod, rx, rz);
            t.setChunkMask(queued.mask);
            System.arraycopy(queued.argb, 0, t.argb, 0, t.argb.length);
            if (t.height != null && queued.height != null) System.arraycopy(queued.height, 0, t.height, 0, t.height.length);
            t.clearDiskDirty();
            t.markHasContent();
            return t;
        }
        if (!Files.isRegularFile(f)) return null;
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(
                new BufferedInputStream(Files.newInputStream(f))))) {
            if (in.readInt() != MAGIC) return null;
            if (in.readUnsignedByte() != VERSION) return null;
            int fileLod = in.readUnsignedByte();
            int frx = in.readInt();
            int frz = in.readInt();
            if (fileLod != lod || frx != rx || frz != rz) return null;
            WorldMapTile t = new WorldMapTile(lod, rx, rz);
            long[] mask = new long[4];
            for (int i = 0; i < 4; i++) mask[i] = in.readLong();
            t.setChunkMask(mask);
            int n = WorldMapCoords.PIXELS;
            for (int i = 0; i < n; i++) t.argb[i] = in.readInt();
            if (t.height != null) {
                for (int i = 0; i < n; i++) t.height[i] = in.readShort();
            }
            t.clearDiskDirty();
            t.markHasContent();
            return t;
        } catch (IOException e) {
            return null;
        }
    }

    /** Copies the tile and queues the write; the tile is clean from now on (a later change dirties it again). */
    static void save(Path dir, WorldMapTile t) {
        Path f = file(dir, t.lod, t.rx, t.rz);
        WorldMapSaveJob job = new WorldMapSaveJob(dir, t);
        PENDING.put(f, job);
        t.clearDiskDirty();
        try {
            IO.execute(() -> {
                try {
                    write(job, f);
                } finally {
                    PENDING.remove(f, job);   // a newer copy queued meanwhile stays
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            PENDING.remove(f, job);
            t.markDiskDirty();
        }
    }

    /** Waits (up to timeoutMs) for the queued writes, e.g. before leaving the world. */
    static void drain(long timeoutMs) {
        try {
            IO.submit(() -> { }).get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
        }
    }

    private static void write(WorldMapSaveJob t, Path f) {
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try {
            Files.createDirectories(t.dir);
            try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(tmp))))) {
                out.writeInt(MAGIC);
                out.writeByte(VERSION);
                out.writeByte(t.lod);
                out.writeInt(t.rx);
                out.writeInt(t.rz);
                for (int i = 0; i < 4; i++) out.writeLong(t.mask[i]);
                int n = WorldMapCoords.PIXELS;
                for (int i = 0; i < n; i++) out.writeInt(t.argb[i]);
                if (t.height != null) {
                    for (int i = 0; i < n; i++) out.writeShort(t.height[i]);
                }
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored2) {
            }
        }
    }

    private static String safe(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(Character.isLetterOrDigit(c) || c == '_' || c == '-' ? c : '_');
        }
        String out = b.toString();
        return out.isEmpty() ? "world" : out;
    }
}
