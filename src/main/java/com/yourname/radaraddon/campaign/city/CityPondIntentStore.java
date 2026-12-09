package com.yourname.radaraddon.campaign.city;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** Bounded, atomic per-city fill intent. This file is separate from the existing city plan and undo-journal formats. */
public final class CityPondIntentStore {
    private static final int MAGIC = 0x43504e44, VERSION = 1;
    public static final int MAX_OMITTED_CHUNKS = 4096;
    private static final long MAX_BYTES = 256L + CityPondSafety.MAX_BLOCKS * 12L + MAX_OMITTED_CHUNKS * 8L;

    private CityPondIntentStore() {}

    public static CityPondIntentState load(Path path, CityPondIdentity expected) throws IOException {
        if (Files.notExists(path)) return CityPondIntentState.empty(expected);
        long size = Files.size(path);
        if (size < 8 || size > MAX_BYTES) throw new IOException("Invalid city pond intent file size: " + size);
        byte[] data = Files.readAllBytes(path);
        if (data.length < 8 || data.length > MAX_BYTES) throw new IOException("City pond intent changed size while reading");
        CRC32 checksum = new CRC32(); checksum.update(data, 0, data.length - 8);
        if (ByteBuffer.wrap(data, data.length - 8, 8).getLong() != checksum.getValue())
            throw new IOException("City pond intent checksum mismatch");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, data.length - 8))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) throw new IOException("Unsupported city pond intent format");
            CityPondIdentity identity = new CityPondIdentity(in.readLong(), in.readLong(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt());
            boolean cancelled = in.readBoolean();
            int count = in.readInt();
            if (count < 0 || count > MAX_OMITTED_CHUNKS) throw new IOException("Invalid omitted city chunk count");
            Set<Long> omitted = new HashSet<>();
            for (int k = 0; k < count; k++) if (!omitted.add(in.readLong())) throw new IOException("Duplicate omitted city chunk");
            CityPondPending pending = null;
            if (in.readBoolean()) {
                long owner = in.readLong();
                int n = in.readInt();
                if (n < 1 || n > CityPondSafety.MAX_BLOCKS) throw new IOException("Invalid pending city pond count");
                List<CityPondPos> blocks = new ArrayList<>(n);
                for (int k = 0; k < n; k++) blocks.add(new CityPondPos(in.readInt(), in.readInt(), in.readInt()));
                pending = new CityPondPending(owner, blocks);
                if (!omitted.containsAll(pending.chunks())) throw new IOException("Pending pond lacks its scenery suppression");
            }
            if (in.available() != 0) throw new IOException("Trailing city pond intent data");
            if (!expected.equals(identity)) {
                // Both explicit cancellation and an empty replacement record retire the previous site before resite runs.
                if (cancelled || (pending == null && omitted.isEmpty())) return CityPondIntentState.empty(expected);
                throw new IOException("City pond intent belongs to a different world or city plan");
            }
            return new CityPondIntentState(identity, pending, omitted, cancelled);
        } catch (IllegalArgumentException failure) {
            throw new IOException("Invalid city pond intent", failure);
        }
    }

    /** Must finish before the first terrain write. No non-atomic fallback: failure leaves the previous valid intent intact. */
    public static void save(Path path, CityPondIntentState state) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeInt(MAGIC); out.writeInt(VERSION);
            CityPondIdentity id = state.identity();
            out.writeLong(id.worldSeed()); out.writeLong(id.citySeed()); out.writeInt(id.city());
            out.writeInt(id.x()); out.writeInt(id.z()); out.writeInt(id.radius()); out.writeInt(id.planner());
            out.writeBoolean(state.cancelled());
            out.writeInt(state.omittedChunks().size());
            for (long c : new TreeSet<>(state.omittedChunks())) out.writeLong(c);
            out.writeBoolean(state.pending() != null);
            if (state.pending() != null) {
                CityPondPending pending = state.pending();
                out.writeLong(pending.ownerChunk()); out.writeInt(pending.blocks().size());
                for (CityPondPos p : pending.blocks()) { out.writeInt(p.x()); out.writeInt(p.y()); out.writeInt(p.z()); }
            }
        }
        byte[] payload = buffer.toByteArray();
        CRC32 checksum = new CRC32(); checksum.update(payload);
        ByteBuffer bytes = ByteBuffer.allocate(payload.length + 8).put(payload).putLong(checksum.getValue());
        bytes.flip();
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            try (FileChannel file = FileChannel.open(temporary, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                while (bytes.hasRemaining()) file.write(bytes);
                file.force(true);
            }
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary); }
    }
}
