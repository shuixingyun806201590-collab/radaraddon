package com.yourname.radaraddon.observer.record;

import java.io.BufferedInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

/**
 * On-disk layout of server recordings (OBS-07): {@code <world>/radaraddon/replays/<id>/recording.properties} plus one client replay
 * file per segment ({@code <dimension>-<index>.rarpl}, codec v4) and, while a segment is open, its raw frame bytes
 * ({@code .frames}). Only the IO thread (ReplayRecordWriter) calls this. Never follows links, never deletes a file it did not name.
 * Pure Java.
 */
public final class ReplayRecordStore {
    public static final String MANIFEST = "recording.properties";
    static final int MAGIC = 0x52415250; // RARP, as ReplayIO
    static final int MAX_DIRS = 512;
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private ReplayRecordStore() {
    }

    public static Path root(Path worldDir) {
        return worldDir.resolve("radaraddon").resolve("replays");
    }

    /** Sortable, path-safe: UTC start time, an ASCII slug of the name, four random hex digits. */
    public static String newId(long epochMs, String name) {
        String slug = name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (slug.length() > 24) slug = slug.substring(0, 24);
        if (slug.isEmpty()) slug = "rec";
        return ID_TIME.format(Instant.ofEpochMilli(epochMs)) + "-" + slug + "-" + UUID.randomUUID().toString().substring(0, 4);
    }

    public static boolean validId(String id) {
        return id != null && id.length() <= 64 && id.matches("[0-9]{8}-[0-9]{6}-[a-z0-9_-]{1,24}-[0-9a-f]{4}");
    }

    public static String segmentFile(String dimension, int index) {
        return dimension.replaceAll("[^a-z0-9_.-]", "_") + "-" + String.format(Locale.ROOT, "%03d", index) + ".rarpl";
    }

    static boolean validSegmentFile(String file) {
        return file != null && file.length() <= 160 && file.matches("[a-z0-9_.-]+-[0-9]{3}\\.rarpl") && !file.contains("..");
    }

    // ---------------------------------------------------------------- segments

    /** Appends raw frame bytes to the open segment's .frames file. */
    static void append(OutputStream frames, byte[] bytes) throws IOException {
        frames.write(bytes);
    }

    static OutputStream openFrames(Path dir, String file) throws IOException {
        Files.createDirectories(dir);
        return Files.newOutputStream(dir.resolve(file + ".frames"), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * Header (ReplayIO v4 layout) + frame count + the appended frames, gzip, to a temporary file, then an atomic move; the .frames file
     * is removed. Returns the compressed size.
     */
    static long writeSegment(Path dir, String file, ReplayRecordHeader h) throws IOException {
        Path frames = dir.resolve(file + ".frames");
        Path target = dir.resolve(file);
        Path temp = dir.resolve(file + "." + UUID.randomUUID() + ".partial");
        try {
            try (OutputStream raw = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW);
                 DataOutputStream out = new DataOutputStream(new GZIPOutputStream(raw, 1 << 16))) {
                writeHeader(out, h);
                out.writeInt(h.frames());
                if (h.frames() > 0) try (InputStream in = new BufferedInputStream(Files.newInputStream(frames), 1 << 16)) {
                    in.transferTo(out);
                }
                out.writeInt(h.events().size());
                for(var event:h.events())event.write(out);
            }
            long size = Files.size(temp);
            if (size > ReplayRecordLimits.MAX_FILE_BYTES) throw new IOException("segment over the client file limit: " + size);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
            return size;
        } finally {
            Files.deleteIfExists(temp);
            Files.deleteIfExists(frames);
        }
    }

    static void writeHeader(DataOutputStream out, ReplayRecordHeader h) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(ReplayRecordLimits.FILE_VERSION);
        string(out, h.dimension());
        out.writeLong(h.startedAtEpochMs());
        string(out, h.stopReason());
        string(out, ReplayRecordLimits.SCOPE_NOTE);
        string(out, h.mapKey());
        out.writeInt(h.kinds().size());
        for (String k : h.kinds()) string(out, k);
        out.writeInt(h.munitions().size());
        for (int i = 0; i < h.munitions().size(); i++) {
            UUID id = h.munitions().get(i);
            out.writeLong(id.getMostSignificantBits());
            out.writeLong(id.getLeastSignificantBits());
            out.writeInt(h.munitionKinds().get(i));
        }
        out.writeInt(h.bodies().size());
        for (ReplayRecordBody b : h.bodies()) {
            out.writeLong(b.id());
            out.writeLong(b.airframeId());
            string(out, b.name());
            out.writeDouble(b.sizeX()); out.writeDouble(b.sizeY()); out.writeDouble(b.sizeZ());
            out.writeInt(b.facing());
            out.writeDouble(b.offsetX()); out.writeDouble(b.offsetY()); out.writeDouble(b.offsetZ());
            out.writeBoolean(b.appearance() != null && b.appearance().complete());
            string(out, b.note());
            out.writeInt(b.blocks());
            if (b.appearance() != null) for (ReplayRecordCell cell : b.appearance().cells()) {
                out.writeInt(cell.x()); out.writeInt(cell.y()); out.writeInt(cell.z());
                string(out, cell.state());
                out.writeInt(cell.materials().size());
                for (var part : new java.util.TreeMap<>(cell.materials()).entrySet()) {
                    string(out, part.getKey()); string(out, part.getValue());
                }
            }
        }
    }

    private static void string(DataOutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    // ---------------------------------------------------------------- manifests

    static void writeManifest(Path dir, ReplayRecordManifest m) throws IOException {
        Files.createDirectories(dir);
        Properties p = new Properties();
        p.setProperty("id", m.id());
        p.setProperty("name", m.name());
        p.setProperty("startedBy", m.startedBy());
        p.setProperty("startedAt", Long.toString(m.startedAtEpochMs()));
        p.setProperty("finished", Boolean.toString(m.finished()));
        p.setProperty("stopReason", m.stopReason());
        p.setProperty("durationMs", Long.toString(m.durationMs()));
        p.setProperty("segments", Integer.toString(m.segments().size()));
        for (int i = 0; i < m.segments().size(); i++) {
            ReplayRecordSegmentInfo s = m.segments().get(i);
            String k = "segment." + i + ".";
            p.setProperty(k + "dimension", s.dimension());
            p.setProperty(k + "index", Integer.toString(s.index()));
            p.setProperty(k + "file", s.file());
            p.setProperty(k + "bytes", Long.toString(s.bytes()));
            p.setProperty(k + "startMs", Long.toString(s.startMs()));
            p.setProperty(k + "durationMs", Long.toString(s.durationMs()));
            p.setProperty(k + "frames", Integer.toString(s.frames()));
        }
        Path temp = dir.resolve(MANIFEST + "." + UUID.randomUUID() + ".partial");
        try {
            try (Writer w = Files.newBufferedWriter(temp, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW)) {
                p.store(w, "radaraddon server recording (OBS-07)");
            }
            Files.move(temp, dir.resolve(MANIFEST), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** null when missing or malformed. */
    static ReplayRecordManifest readManifest(Path dir) {
        Path file = dir.resolve(MANIFEST);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            if (Files.size(file) > 256 * 1024) return null;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(r);
            }
            String id = p.getProperty("id", "");
            if (!validId(id) || !id.equals(dir.getFileName().toString())) return null;
            int n = Integer.parseInt(p.getProperty("segments", "0"));
            if (n < 0 || n > 4096) return null;
            List<ReplayRecordSegmentInfo> segments = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                String k = "segment." + i + ".";
                String f = p.getProperty(k + "file", "");
                if (!validSegmentFile(f)) return null;
                segments.add(new ReplayRecordSegmentInfo(p.getProperty(k + "dimension", ""), Integer.parseInt(p.getProperty(k + "index", "0")), f,
                        Long.parseLong(p.getProperty(k + "bytes", "0")), Long.parseLong(p.getProperty(k + "startMs", "0")),
                        Long.parseLong(p.getProperty(k + "durationMs", "0")), Integer.parseInt(p.getProperty(k + "frames", "0"))));
            }
            return new ReplayRecordManifest(id, p.getProperty("name", ""), p.getProperty("startedBy", ""), Long.parseLong(p.getProperty("startedAt", "0")),
                    Boolean.parseBoolean(p.getProperty("finished", "false")), p.getProperty("stopReason", ""), Long.parseLong(p.getProperty("durationMs", "0")), segments);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Recordings under root with a readable manifest, newest first; at most MAX_DIRS directories are looked at. */
    static List<ReplayRecordManifest> list(Path root) throws IOException {
        List<ReplayRecordManifest> out = new ArrayList<>();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return out;
        int seen = 0;
        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(root)) {
            for (Path d : dirs) {
                if (++seen > MAX_DIRS) break;
                if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS) || !validId(d.getFileName().toString())) continue;
                ReplayRecordManifest m = readManifest(d);
                if (m != null) out.add(m);
            }
        }
        out.sort(Comparator.comparingLong(ReplayRecordManifest::startedAtEpochMs).thenComparing(ReplayRecordManifest::id).reversed());
        return out;
    }

    /** Bytes of the regular files directly in a recording directory (what retention counts). */
    static long size(Path dir) throws IOException {
        long n = 0;
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path f : files) if (Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) n += Files.size(f);
        }
        return n;
    }

    /** Unfinished recordings other than the active one (server stopped or crashed mid-segment): drop the open frames, mark finished. */
    static int recover(Path root, String activeId) throws IOException {
        int fixed = 0;
        for (ReplayRecordManifest m : list(root)) {
            if (m.finished() || m.id().equals(activeId)) continue;
            Path dir = root.resolve(m.id());
            try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.frames")) {
                for (Path f : files) if (Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) Files.delete(f);
            }
            writeManifest(dir, m.finish("服务器中断，未保存的最后一段已丢弃", m.durationMs()));
            fixed++;
        }
        return fixed;
    }

    /**
     * Deletes the oldest recordings (never activeId) until all of them together use at most retainBytes. Only files this store names
     * (manifest, .rarpl, .frames, .partial) are deleted; a directory holding anything else is left in place. Returns the deleted ids.
     */
    static List<String> prune(Path root, long retainBytes, String activeId) throws IOException {
        List<ReplayRecordManifest> all = list(root);
        long total = 0;
        List<Long> sizes = new ArrayList<>();
        for (ReplayRecordManifest m : all) {
            long s = size(root.resolve(m.id()));
            sizes.add(s);
            total += s;
        }
        List<String> deleted = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && total > retainBytes; i--) {   // list is newest first
            ReplayRecordManifest m = all.get(i);
            if (m.id().equals(activeId)) continue;
            delete(root.resolve(m.id()));
            total -= sizes.get(i);
            deleted.add(m.id());
        }
        return deleted;
    }

    private static void delete(Path dir) throws IOException {
        boolean foreign = false;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir)) {
            for (Path f : files) {
                String n = f.getFileName().toString();
                boolean ours = Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)
                        && (n.equals(MANIFEST) || n.endsWith(".rarpl") || n.endsWith(".frames") || n.endsWith(".partial"));
                if (ours) Files.delete(f);
                else foreign = true;
            }
        }
        if (!foreign) Files.deleteIfExists(dir);
    }

    /** A listed segment's bytes for a download; the file must be named by that recording's manifest. */
    static byte[] readSegment(Path root, String id, String file) throws IOException {
        if (!validId(id) || !validSegmentFile(file)) throw new IOException("无效的录像编号或分段");
        Path dir = root.resolve(id);
        ReplayRecordManifest m = readManifest(dir);
        if (m == null) throw new IOException("录像不存在");
        boolean listed = false;
        for (ReplayRecordSegmentInfo s : m.segments()) listed |= s.file().equals(file);
        if (!listed) throw new IOException("分段不在录像清单中");
        Path f = dir.resolve(file);
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > ReplayRecordLimits.MAX_FILE_BYTES) throw new IOException("分段文件缺失或过大");
        return Files.readAllBytes(f);
    }
}
