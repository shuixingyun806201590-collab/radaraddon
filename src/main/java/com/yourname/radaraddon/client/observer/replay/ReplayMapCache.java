package com.yourname.radaraddon.client.observer.replay;

import java.io.IOException;
import java.nio.file.*;
import java.util.LinkedHashMap;
import com.yourname.radaraddon.gps.GpsTileCodec;

/** One screen's read-only decoded tile LRU. Only its single disk worker may use this object. */
public final class ReplayMapCache {
    private final LinkedHashMap<Path, ReplayMapCachedTile> entries = new LinkedHashMap<>(64, .75f, true);

    ReplayGpsTile read(Path dir, int lod, int rx, int rz) throws IOException {
        Path file = dir.resolve("l" + lod + "_" + rx + "_" + rz + ".bin");
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) { entries.remove(file); return null; }
        if (Files.isSymbolicLink(file) || !file.toRealPath().getParent().equals(dir.toRealPath()))
            throw new IOException("缓存文件越界");
        var modified = Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS);
        long bytes = Files.size(file);
        ReplayMapCachedTile cached = entries.get(file);
        if (cached != null && cached.bytes() == bytes && cached.modified().equals(modified)) return cached.tile();
        entries.remove(file);
        var data = GpsTileCodec.read(file, lod, rx, rz);
        if (data == null) return null;
        var tile = new ReplayGpsTile(data.colors(), data.heights(), data.quality());
        entries.put(file, new ReplayMapCachedTile(modified, bytes, tile));
        while (entries.size() > ReplayMapArchive.MAX_TILES) entries.remove(entries.keySet().iterator().next());
        return tile;
    }

    public void clear() { entries.clear(); }
}
