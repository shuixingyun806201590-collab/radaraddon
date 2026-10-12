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

/** 世界图磁盘：{@code radaraddon/worldmap/<world>/<dim>/l{n}_x_z.bin}，无洞穴层。 */
final class WorldMapDisk {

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
        return dir != null && Files.isRegularFile(file(dir, lod, rx, rz));
    }

    static WorldMapTile load(Path dir, int lod, int rx, int rz) {
        Path f = file(dir, lod, rx, rz);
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

    static void save(Path dir, WorldMapTile t) {
        Path f = file(dir, t.lod, t.rx, t.rz);
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try {
            Files.createDirectories(dir);
            try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(tmp))))) {
                out.writeInt(MAGIC);
                out.writeByte(VERSION);
                out.writeByte(t.lod);
                out.writeInt(t.rx);
                out.writeInt(t.rz);
                long[] mask = t.chunkMask();
                for (int i = 0; i < 4; i++) out.writeLong(mask[i]);
                int n = WorldMapCoords.PIXELS;
                for (int i = 0; i < n; i++) out.writeInt(t.argb[i]);
                if (t.height != null) {
                    for (int i = 0; i < n; i++) out.writeShort(t.height[i]);
                }
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            t.clearDiskDirty();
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
