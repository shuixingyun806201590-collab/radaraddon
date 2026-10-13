package com.yourname.radaraddon.deadlystrike.v2;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;

/** Immutable hulls and revisions become visible with one atomic catalog commit. */
public final class DsAssetRepository {
    private static final Object COMMIT_LOCK = new Object();
    private static final int MAX_HULL_BYTES = 16 * 1024 * 1024;
    private final Path root;
    private boolean failNext;
    public DsAssetRepository(Path root) { this.root = root.toAbsolutePath().normalize(); }
    public void failNextWrite() { failNext = true; }

    public DsAssetResult replay(String requestId, String payloadHash) throws IOException {
        synchronized (COMMIT_LOCK) { return replay(readState(), requestId, payloadHash); }
    }
    private DsAssetResult replay(Properties state, String requestId, String payloadHash) throws IOException {
        String value = state.getProperty("request." + key(requestId));
        if (value == null) {
            // Old hash-only receipts cannot prove the original committed result.
            if (Files.exists(root.resolve("requests").resolve(legacyName(requestId) + ".txt")))
                return new DsAssetResult("STALE_REQUEST", null, requestId);
            return null;
        }
        int split = value.indexOf('\n');
        if (split < 0) throw new IOException("invalid receipt");
        if (!value.substring(0, split).equals(payloadHash)) return new DsAssetResult("REJECTED", null, requestId);
        return new DsAssetResult("OK", decode(value.substring(split + 1)), requestId);
    }
    public DsAssetResult save(DsAiAsset asset, int expectedRevision, String requestId) throws IOException {
        if (asset == null) return new DsAssetResult("REJECTED", null, requestId);
        return commit(asset, expectedRevision, requestId, DsAssetCodec.hash(DsAssetCodec.encode(asset)), null);
    }
    public DsAssetResult commit(DsAiAsset asset, int expectedRevision, String requestId,
                                String payloadHash, byte[] hull) throws IOException {
        if (asset == null || requestId == null || requestId.isBlank() || requestId.length() > 256)
            return new DsAssetResult("REJECTED", null, requestId);
        synchronized (COMMIT_LOCK) {
            Properties state = readState();
            DsAssetResult replay = replay(state, requestId, payloadHash);
            if (replay != null) return replay;
            DsAiAsset old = load(state, asset.ref.assetId);
            int have = old == null ? 0 : old.ref.revision;
            if (have != expectedRevision || asset.ref.revision != have + 1)
                return new DsAssetResult("CONFLICT", null, requestId);
            if (failNext) { failNext = false; return new DsAssetResult("IO", null, requestId); }
            if ("FULL".equals(asset.kind)) {
                if (hull != null) stageHull(asset, hull);
                byte[] verified = readHull(asset);
                if (verified.length == 0) throw new IOException("empty hull");
            }
            String canonical = DsAssetCodec.encode(asset);
            String id = key(asset.ref.assetId);
            if (old != null) state.setProperty("revision." + id + "." + have, DsAssetCodec.encode(old));
            state.setProperty("revision." + id + "." + asset.ref.revision, canonical);
            state.setProperty("asset." + id, canonical);
            state.setProperty("request." + key(requestId), payloadHash + "\n" + canonical);
            Files.createDirectories(root);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            state.store(bytes, "DS asset catalog v1");
            Path tmp = root.resolve("catalog.tmp");
            durableWrite(tmp, bytes.toByteArray());
            Files.move(tmp, root.resolve("catalog.properties"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return new DsAssetResult("OK", asset, requestId);
        }
    }
    /** Atomically record the original imported revision, including a later new-request re-import. */
    public DsAssetResult importOnce(DsAiAsset asset, String request, String payload, byte[] hull) throws IOException {
        synchronized (COMMIT_LOCK) {
            Properties state = readState();
            DsAssetResult replay = replay(state, request, payload);
            if (replay != null) return replay;
            String original = state.getProperty("revision." + key(asset.ref.assetId) + ".1");
            if (original == null) return commit(asset, 0, request, payload, hull);
            DsAiAsset first = decode(original);
            if (!original.equals(DsAssetCodec.encode(asset))) return new DsAssetResult("CONFLICT", null, request);
            state.setProperty("request." + key(request), payload + "\n" + original);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            state.store(bytes, "DS asset catalog v1");
            Path tmp = root.resolve("catalog.tmp");
            durableWrite(tmp, bytes.toByteArray());
            Files.move(tmp, root.resolve("catalog.properties"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return new DsAssetResult("OK", first, request);
        }
    }
    public byte[] loadHull(DsAiAsset asset) throws IOException {
        synchronized (COMMIT_LOCK) { return readHull(asset); }
    }
    public DsAiAsset load(String assetId) throws IOException {
        synchronized (COMMIT_LOCK) { return load(readState(), assetId); }
    }
    public byte[] loadHull(String assetId) throws IOException {
        synchronized (COMMIT_LOCK) {
            DsAiAsset asset = load(readState(), assetId);
            if (asset == null || !"FULL".equals(asset.kind)) throw new IOException("no full asset");
            return readHull(asset);
        }
    }
    private DsAiAsset load(Properties state, String assetId) throws IOException {
        String current = state.getProperty("asset." + key(assetId));
        if (current != null) return decode(current);
        Path legacy = root.resolve(legacyName(assetId)).resolve("current.txt");
        return Files.isRegularFile(legacy) ? decode(Files.readString(legacy, StandardCharsets.UTF_8)) : null;
    }
    private Properties readState() throws IOException {
        Properties state = new Properties();
        Path path = root.resolve("catalog.properties");
        if (Files.exists(path)) try (InputStream in = Files.newInputStream(path)) { state.load(in); }
        return state;
    }
    private void stageHull(DsAiAsset asset, byte[] hull) throws IOException {
        if (hull.length == 0 || hull.length > MAX_HULL_BYTES || !DsBlueprintService.sha(hull).equals(asset.hullHash))
            throw new IOException("invalid hull");
        Path stage = root.resolve(legacyName(asset.ref.assetId));
        Files.createDirectories(stage);
        Path tmp = stage.resolve("hull.tmp");
        durableWrite(tmp, hull);
        Path blob = blob(asset.hullHash);
        Files.createDirectories(blob.getParent());
        Files.move(tmp, blob, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
    private byte[] readHull(DsAiAsset asset) throws IOException {
        Path file = blob(asset.hullHash);
        if (!Files.isRegularFile(file)) file = root.resolve(legacyName(asset.ref.assetId)).resolve("hull.bin");
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_HULL_BYTES) throw new IOException("missing hull");
        byte[] bytes = Files.readAllBytes(file);
        if (!DsBlueprintService.sha(bytes).equals(asset.hullHash)) throw new IOException("hull hash mismatch");
        return bytes;
    }
    private Path blob(String hash) throws IOException {
        if (hash == null || !hash.matches("[a-f0-9]{64}")) throw new IOException("invalid hull hash");
        return root.resolve("blobs").resolve(hash + ".bin");
    }
    public java.util.List<DsAiAsset> list() throws IOException {
        synchronized (COMMIT_LOCK) {
            Properties state = readState();
            java.util.List<DsAiAsset> out = new java.util.ArrayList<>();
            for (String name : state.stringPropertyNames()) {
                if (name.startsWith("asset.")) out.add(decode(state.getProperty(name)));
            }
            return out;
        }
    }
    private static DsAiAsset decode(String text) throws IOException {
        DsAiAsset asset = DsAssetCodec.decode(text);
        if (asset == null) throw new IOException("invalid asset");
        return asset;
    }
    private static void durableWrite(Path path, byte[] bytes) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        }
    }
    private static String key(String text) { return DsAssetCodec.hash(text); }
    private static String legacyName(String id) { return id.replace(':', '_').replace('/', '_').replace('\\', '_'); }
}
