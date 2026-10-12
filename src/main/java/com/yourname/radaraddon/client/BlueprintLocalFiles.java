package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 单人导出的蓝图文件：{@code .minecraft/radaraddon/blueprints/*.radarship} */
public final class BlueprintLocalFiles {

    public static final String EXT = ".radarship";

    private BlueprintLocalFiles() {}

    public static final class Entry {
        public final String name;
        public final Path path;
        public final long size;
        public final long mtime;

        Entry(String name, Path path, long size, long mtime) {
            this.name = name;
            this.path = path;
            this.size = size;
            this.mtime = mtime;
        }
    }

    public static Path dir() {
        Minecraft mc = Minecraft.getInstance();
        Path root = mc.gameDirectory.toPath().resolve("radaraddon").resolve("blueprints");
        try {
            Files.createDirectories(root);
        } catch (IOException ignored) {}
        return root;
    }

    public static String sanitize(String raw) {
        if (raw == null) raw = "";
        String s = raw.replaceAll("[^\\w\\u4e00-\\u9fff\\-]+", "_");
        if (s.length() > 40) s = s.substring(0, 40);
        if (s.isBlank()) s = "ship";
        return s;
    }

    public static List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        Path d = dir();
        try {
            if (!Files.isDirectory(d)) return out;
            try (var stream = Files.list(d)) {
                stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXT))
                        .forEach(p -> {
                            try {
                                String fn = p.getFileName().toString();
                                String name = fn.substring(0, fn.length() - EXT.length());
                                out.add(new Entry(name, p, Files.size(p), Files.getLastModifiedTime(p).toMillis()));
                            } catch (IOException ignored) {}
                        });
            }
        } catch (IOException ignored) {}
        out.sort(Comparator.comparingLong((Entry e) -> e.mtime).reversed());
        return out;
    }

    public static Path write(String name, byte[] compressed) throws IOException {
        String base = sanitize(name);
        Path d = dir();
        Path dest = d.resolve(base + EXT);
        int n = 2;
        while (Files.exists(dest)) {
            dest = d.resolve(base + "_" + n + EXT);
            n++;
            if (n > 99) break;
        }
        Files.write(dest, compressed == null ? new byte[0] : compressed);
        return dest;
    }

    public static byte[] read(Path path) throws IOException {
        return Files.readAllBytes(path);
    }

    public static CompoundTag readNbt(byte[] compressed) throws IOException {
        return NbtIo.readCompressed(new ByteArrayInputStream(compressed));
    }

    public static byte[] toCompressed(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bos);
        return bos.toByteArray();
    }
}
