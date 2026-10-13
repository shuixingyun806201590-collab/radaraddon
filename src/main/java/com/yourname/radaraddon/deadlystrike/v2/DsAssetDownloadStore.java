package com.yourname.radaraddon.deadlystrike.v2;

import java.nio.file.*;
import java.util.*;

/** Requested, bounded downloads. Identity and hash accompany every chunk. */
public final class DsAssetDownloadStore {
    private final DsAssetTransfer transfer = new DsAssetTransfer();
    private final Map<String, Long> expected = new LinkedHashMap<>();
    private final Map<String, String> headers = new HashMap<>();
    public synchronized void expect(String request, long now) {
        expire(now);
        if (request == null || request.isBlank() || request.length() > 64) return;
        if (expected.size() >= DsAssetLimits.MAX_SESSIONS) cancel(expected.keySet().iterator().next());
        expected.put(request, now);
    }
    public synchronized void cancel(String request) {
        expected.remove(request); headers.remove(request); transfer.cancel("server", request);
    }
    public synchronized void clear() { expected.clear(); headers.clear(); transfer.clear(); }
    public synchronized void expire(long now) {
        for (var e : new ArrayList<>(expected.entrySet()))
            if (now < e.getValue() || now - e.getValue() > 200) cancel(e.getKey());
        transfer.expire(now);
    }
    public synchronized String accept(Path directory, String request, String name, int total, String hash,
                                      int index, int count, byte[] bytes, long now) {
        expire(now);
        if (!expected.containsKey(request)) return "IGNORED";
        if (name == null || name.length() > 64 || !name.matches("[a-z0-9_]+\\.dsai2")
                || bytes == null || index < 0 || index >= count) { cancel(request); return "REJECTED"; }
        String header = name + ":" + total + ":" + hash + ":" + count;
        String previous = headers.putIfAbsent(request, header);
        if ((previous != null && !previous.equals(header))
                || !"OK".equals(transfer.begin("server", request, total, count, hash, now))
                || !"OK".equals(transfer.chunk("server", request, index, bytes))) {
            cancel(request); return "REJECTED";
        }
        if (!"OK".equals(transfer.end("server", request, hash))) {
            if (transfer.contains("server", request)) return "PARTIAL";
            cancel(request); return "REJECTED";
        }
        byte[] body = transfer.take("server", request);
        cancel(request);
        if (body == null) return "REJECTED";
        Path temp = null;
        try {
            Files.createDirectories(directory);
            temp = Files.createTempFile(directory, "ds-download-", ".tmp");
            Files.write(temp, body);
            Files.move(temp, directory.resolve(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return "OK";
        } catch (Exception ex) { return "IO"; }
        finally { if (temp != null) try { Files.deleteIfExists(temp); } catch (java.io.IOException ignored) {} }
    }
}
