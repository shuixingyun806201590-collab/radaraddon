package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import net.minecraft.network.FriendlyByteBuf;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Client GUI sync snapshot (colored schematic + elev/layer maps + analysis text).
 */
public final class ShipYardSnapshot {

    public static final int PREVIEW_RGB_BYTES = 128 * 96 * 2;
    public static final int PREVIEW_MAP_BYTES = 128 * 96;
    public static final int PREVIEW_BYTES = (80 * 64 + 7) / 8;

    public String playerName = "";
    public int slotCap;
    public int vaultUsed;
    public long boundShipId;
    public long cooldownLeftMs;
    public long pendingBalance;
    public int invCheque;
    /** 绑定船实时状态（无绑定时 boundLoaded=false） */
    public boolean boundLoaded;
    public String boundShipName = "";
    public String boundDim = "";
    public double boundX;
    public double boundY;
    public double boundZ;
    public int boundSizeX;
    public int boundSizeY;
    public int boundSizeZ;
    public long boundSinceMs;
    /** 协议 254：最多 2 艘世界绑定（含未加载时的 lastKnown） */
    public final List<BoundMeta> boundShips = new ArrayList<>();
    /** 船体保险 meta（不含冻结蓝图） */
    public boolean hasInsurance;
    public String insuranceName = "";
    public int insuranceBlocks;
    public int insurancePremium;
    public long insuranceExpiresAt;
    public int insuranceClaimsLeft;
    public final List<String> partners = new ArrayList<>();
    public final List<String> joinedShares = new ArrayList<>();
    public final List<VaultMeta> vault = new ArrayList<>();
    public final List<MarketMeta> market = new ArrayList<>();
    public final List<UnclaimedMeta> unclaimed = new ArrayList<>();
    public final List<YardAuditEntry> audit = new ArrayList<>();
    public boolean admin;
    /** 协议 256：设计局 */
    public final List<BureauMeta> bureaus = new ArrayList<>();
    public final List<CatalogMeta> catalog = new ArrayList<>();
    public final List<OrderMeta> orders = new ArrayList<>();
    public final List<UUID> unlocked = new ArrayList<>();
    public UUID viewedBureauId = new UUID(0, 0);

    private static byte[] emptyPreview() {
        return new byte[PREVIEW_RGB_BYTES];
    }

    private static byte[] emptyMap() {
        byte[] m = new byte[PREVIEW_MAP_BYTES];
        Arrays.fill(m, (byte) 0xFF);
        return m;
    }

    private static void writePreviewPack(FriendlyByteBuf buf,
                                         byte[] topRgb, byte[] sideRgb, byte[] frontRgb, byte[] backRgb,
                                         byte[] topElev, byte[] sideElev,
                                         byte[] topLayer, byte[] sideLayer,
                                         byte[] notes) {
        writeCompressed(buf, topRgb, PREVIEW_RGB_BYTES);
        writeCompressed(buf, sideRgb, PREVIEW_RGB_BYTES);
        writeCompressed(buf, frontRgb, PREVIEW_RGB_BYTES);
        writeCompressed(buf, backRgb, PREVIEW_RGB_BYTES);
        writeCompressed(buf, topElev, PREVIEW_MAP_BYTES);
        writeCompressed(buf, sideElev, PREVIEW_MAP_BYTES);
        writeCompressed(buf, topLayer, PREVIEW_MAP_BYTES);
        writeCompressed(buf, sideLayer, PREVIEW_MAP_BYTES);
        writeNotes(buf, notes);
    }

    private static void writeNotes(FriendlyByteBuf buf, byte[] notes) {
        byte[] data = notes == null ? new byte[0] : notes;
        if (data.length > BlueprintSchematicNotes.MAX_BYTES) {
            data = Arrays.copyOf(data, BlueprintSchematicNotes.MAX_BYTES);
        }
        buf.writeVarInt(data.length);
        if (data.length > 0) buf.writeBytes(data);
    }

    private static byte[] readNotes(FriendlyByteBuf buf) {
        int len = buf.readVarInt();
        if (len <= 0 || len > BlueprintSchematicNotes.MAX_BYTES + 512) return new byte[0];
        byte[] data = new byte[len];
        buf.readBytes(data);
        return data;
    }

    private static PreviewPack readPreviewPack(FriendlyByteBuf buf) {
        return new PreviewPack(
                readCompressed(buf, PREVIEW_RGB_BYTES),
                readCompressed(buf, PREVIEW_RGB_BYTES),
                readCompressed(buf, PREVIEW_RGB_BYTES),
                readCompressed(buf, PREVIEW_RGB_BYTES),
                readCompressed(buf, PREVIEW_MAP_BYTES),
                readCompressed(buf, PREVIEW_MAP_BYTES),
                readCompressed(buf, PREVIEW_MAP_BYTES),
                readCompressed(buf, PREVIEW_MAP_BYTES),
                readNotes(buf)
        );
    }

    public record PreviewPack(byte[] top, byte[] side, byte[] front, byte[] back,
                              byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                              byte[] notes) {}

    public static void writeUtfClamped(FriendlyByteBuf buf, String s, int max) {
        if (s == null) s = "";
        if (max < 0) max = 0;
        if (s.length() > max) s = s.substring(0, max);
        buf.writeUtf(s, max);
    }

    public static String clampUtf(String s, int max) {
        if (s == null) return "";
        if (max <= 0) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    public static void writePreviewPackPublic(FriendlyByteBuf buf,
                                             byte[] topRgb, byte[] sideRgb, byte[] frontRgb, byte[] backRgb,
                                             byte[] topElev, byte[] sideElev,
                                             byte[] topLayer, byte[] sideLayer,
                                             byte[] notes) {
        writePreviewPack(buf, topRgb, sideRgb, frontRgb, backRgb, topElev, sideElev, topLayer, sideLayer, notes);
    }

    public static PreviewPack readPreviewPackPublic(FriendlyByteBuf buf) {
        return readPreviewPack(buf);
    }

    private static void writeCompressed(FriendlyByteBuf buf, byte[] raw, int expectLen) {
        byte[] data = raw != null && raw.length == expectLen ? raw
                : (expectLen == PREVIEW_MAP_BYTES ? emptyMap() : emptyPreview());
        Deflater def = new Deflater(Deflater.BEST_SPEED);
        def.setInput(data);
        def.finish();
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.min(4096, data.length / 2 + 64));
        byte[] chunk = new byte[1024];
        while (!def.finished()) {
            int n = def.deflate(chunk);
            if (n > 0) bos.write(chunk, 0, n);
            else break;
        }
        def.end();
        byte[] packed = bos.toByteArray();
        buf.writeVarInt(packed.length);
        buf.writeBytes(packed);
    }

    private static byte[] readCompressed(FriendlyByteBuf buf, int expectLen) {
        int len = buf.readVarInt();
        if (len < 0 || len > expectLen + 1024) {
            return expectLen == PREVIEW_MAP_BYTES ? emptyMap() : emptyPreview();
        }
        byte[] packed = new byte[len];
        buf.readBytes(packed);
        try {
            Inflater inf = new Inflater();
            inf.setInput(packed);
            byte[] out = new byte[expectLen];
            int n = inf.inflate(out);
            inf.end();
            if (n != expectLen) {
                return expectLen == PREVIEW_MAP_BYTES ? emptyMap() : emptyPreview();
            }
            return out;
        } catch (Exception e) {
            return expectLen == PREVIEW_MAP_BYTES ? emptyMap() : emptyPreview();
        }
    }

    public record BoundMeta(long shipId, String name, boolean loaded, String dim,
                            double x, double y, double z,
                            int sizeX, int sizeY, int sizeZ, long sinceMs) {
        public void write(FriendlyByteBuf buf) {
            buf.writeLong(shipId);
            writeUtfClamped(buf, name, 48);
            buf.writeBoolean(loaded);
            writeUtfClamped(buf, dim, 96);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeVarInt(Math.max(0, sizeX));
            buf.writeVarInt(Math.max(0, sizeY));
            buf.writeVarInt(Math.max(0, sizeZ));
            buf.writeLong(sinceMs);
        }

        public static BoundMeta read(FriendlyByteBuf buf) {
            return new BoundMeta(
                    buf.readLong(),
                    buf.readUtf(48),
                    buf.readBoolean(),
                    buf.readUtf(96),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readLong());
        }
    }

    public record VaultMeta(UUID id, String name, int blocks, boolean listed, String ownerName,
                            int sizeX, int sizeY, int sizeZ, String analysis,
                            byte[] previewTop, byte[] previewSide, byte[] previewEnd, byte[] previewBack,
                            byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                            byte[] notes) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            writeUtfClamped(buf, name, 48);
            buf.writeVarInt(blocks);
            buf.writeBoolean(listed);
            writeUtfClamped(buf, ownerName, 32);
            buf.writeVarInt(Math.max(0, sizeX));
            buf.writeVarInt(Math.max(0, sizeY));
            buf.writeVarInt(Math.max(0, sizeZ));
            writeUtfClamped(buf, analysis, 2000);
            writePreviewPack(buf, previewTop, previewSide, previewEnd, previewBack,
                    topElev, sideElev, topLayer, sideLayer, notes);
        }

        public static VaultMeta read(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            String name = buf.readUtf(48);
            int blocks = buf.readVarInt();
            boolean listed = buf.readBoolean();
            String owner = buf.readUtf(32);
            int sx = buf.readVarInt();
            int sy = buf.readVarInt();
            int sz = buf.readVarInt();
            String analysis = buf.readUtf(2000);
            PreviewPack p = readPreviewPack(buf);
            return new VaultMeta(id, name, blocks, listed, owner, sx, sy, sz, analysis,
                    p.top, p.side, p.front, p.back, p.topElev, p.sideElev, p.topLayer, p.sideLayer, p.notes);
        }
    }

    public record MarketMeta(UUID listingId, UUID storageId, String title, String desc,
                             int price, String seller, long expiresAt,
                             int sizeX, int sizeY, int sizeZ, String analysis,
                             byte[] previewTop, byte[] previewSide, byte[] previewEnd, byte[] previewBack,
                             byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                             int blocks, byte[] notes) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(listingId);
            buf.writeUUID(storageId);
            writeUtfClamped(buf, title, 48);
            writeUtfClamped(buf, desc, 120);
            buf.writeVarInt(price);
            writeUtfClamped(buf, seller, 32);
            buf.writeLong(expiresAt);
            buf.writeVarInt(blocks);
            buf.writeVarInt(Math.max(0, sizeX));
            buf.writeVarInt(Math.max(0, sizeY));
            buf.writeVarInt(Math.max(0, sizeZ));
            writeUtfClamped(buf, analysis, 2000);
            writePreviewPack(buf, previewTop, previewSide, previewEnd, previewBack,
                    topElev, sideElev, topLayer, sideLayer, notes);
        }

        public static MarketMeta read(FriendlyByteBuf buf) {
            UUID lid = buf.readUUID();
            UUID sid = buf.readUUID();
            String title = buf.readUtf(48);
            String desc = buf.readUtf(120);
            int price = buf.readVarInt();
            String seller = buf.readUtf(32);
            long exp = buf.readLong();
            int blocks = buf.readVarInt();
            int sx = buf.readVarInt();
            int sy = buf.readVarInt();
            int sz = buf.readVarInt();
            String analysis = buf.readUtf(2000);
            PreviewPack p = readPreviewPack(buf);
            return new MarketMeta(lid, sid, title, desc, price, seller, exp, sx, sy, sz, analysis,
                    p.top, p.side, p.front, p.back, p.topElev, p.sideElev, p.topLayer, p.sideLayer,
                    blocks, p.notes);
        }
    }

    public record UnclaimedMeta(UUID id, String name, int blocks, String reason,
                                String former, String nearest, long reclaimedAt, long expiresAt,
                                String lastPos,
                                int sizeX, int sizeY, int sizeZ, String analysis,
                                byte[] previewTop, byte[] previewSide, byte[] previewEnd, byte[] previewBack,
                                byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                byte[] notes) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            writeUtfClamped(buf, name, 48);
            buf.writeVarInt(blocks);
            writeUtfClamped(buf, reason, 160);
            writeUtfClamped(buf, former == null ? "-" : former, 32);
            writeUtfClamped(buf, nearest == null ? "-" : nearest, 32);
            buf.writeLong(reclaimedAt);
            buf.writeLong(expiresAt);
            writeUtfClamped(buf, lastPos == null ? "-" : lastPos, 96);
            buf.writeVarInt(Math.max(0, sizeX));
            buf.writeVarInt(Math.max(0, sizeY));
            buf.writeVarInt(Math.max(0, sizeZ));
            writeUtfClamped(buf, analysis, 2000);
            writePreviewPack(buf, previewTop, previewSide, previewEnd, previewBack,
                    topElev, sideElev, topLayer, sideLayer, notes);
        }

        public static UnclaimedMeta read(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            String name = buf.readUtf(48);
            int blocks = buf.readVarInt();
            String reason = buf.readUtf(160);
            String former = buf.readUtf(32);
            String nearest = buf.readUtf(32);
            long at = buf.readLong();
            long exp = buf.readLong();
            String lastPos = buf.readUtf(96);
            int sx = buf.readVarInt();
            int sy = buf.readVarInt();
            int sz = buf.readVarInt();
            String analysis = buf.readUtf(2000);
            PreviewPack p = readPreviewPack(buf);
            return new UnclaimedMeta(id, name, blocks, reason, former, nearest, at, exp, lastPos,
                    sx, sy, sz, analysis, p.top, p.side, p.front, p.back,
                    p.topElev, p.sideElev, p.topLayer, p.sideLayer, p.notes);
        }
    }

    public record BureauMeta(UUID id, String owner, String name, String tagline, String intro,
                             int shipCount, boolean mine) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            writeUtfClamped(buf, owner, 32);
            writeUtfClamped(buf, name, 32);
            writeUtfClamped(buf, tagline, 48);
            writeUtfClamped(buf, intro, 400);
            buf.writeVarInt(Math.max(0, shipCount));
            buf.writeBoolean(mine);
        }

        public static BureauMeta read(FriendlyByteBuf buf) {
            return new BureauMeta(buf.readUUID(), buf.readUtf(32), buf.readUtf(32),
                    buf.readUtf(48), buf.readUtf(400), buf.readVarInt(), buf.readBoolean());
        }
    }

    public record CatalogMeta(UUID id, UUID bureauId, String name, byte kind, int price, long cdMs,
                              int blocks, int sizeX, int sizeY, int sizeZ, int sortOrder,
                              boolean freeUnlock, boolean owned, boolean locked, long readyAtMs,
                              List<UUID> prereqs, String analysis,
                              byte[] previewTop, byte[] previewSide, byte[] previewEnd, byte[] previewBack,
                              byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                              byte[] notes, String manual) {
        public boolean instant() {
            return kind == 0 || cdMs <= 0;
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUUID(bureauId == null ? new UUID(0, 0) : bureauId);
            writeUtfClamped(buf, name, 48);
            buf.writeByte(kind);
            buf.writeVarInt(Math.max(0, price));
            buf.writeVarLong(Math.max(0, cdMs));
            buf.writeVarInt(Math.max(0, blocks));
            buf.writeVarInt(Math.max(0, sizeX));
            buf.writeVarInt(Math.max(0, sizeY));
            buf.writeVarInt(Math.max(0, sizeZ));
            buf.writeVarInt(Math.max(0, sortOrder));
            buf.writeBoolean(freeUnlock);
            buf.writeBoolean(owned);
            buf.writeBoolean(locked);
            buf.writeLong(readyAtMs);
            List<UUID> pre = prereqs == null ? List.of() : prereqs;
            buf.writeVarInt(Math.min(4, pre.size()));
            for (int i = 0; i < Math.min(4, pre.size()); i++) buf.writeUUID(pre.get(i));
            writeUtfClamped(buf, analysis, 2000);
            writePreviewPack(buf, previewTop, previewSide, previewEnd, previewBack,
                    topElev, sideElev, topLayer, sideLayer, notes);
            writeUtfClamped(buf, manual, 400);
        }

        public static CatalogMeta read(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            UUID bureau = buf.readUUID();
            String name = buf.readUtf(48);
            byte kind = buf.readByte();
            int price = buf.readVarInt();
            long cd = buf.readVarLong();
            int blocks = buf.readVarInt();
            int sx = buf.readVarInt();
            int sy = buf.readVarInt();
            int sz = buf.readVarInt();
            int sort = buf.readVarInt();
            boolean free = buf.readBoolean();
            boolean owned = buf.readBoolean();
            boolean locked = buf.readBoolean();
            long ready = buf.readLong();
            int pn = buf.readVarInt();
            List<UUID> pre = new ArrayList<>(pn);
            for (int i = 0; i < pn && i < 4; i++) pre.add(buf.readUUID());
            String analysis = buf.readUtf(2000);
            PreviewPack p = readPreviewPack(buf);
            String manual = buf.readUtf(400);
            return new CatalogMeta(id, bureau, name, kind, price, cd, blocks, sx, sy, sz, sort,
                    free, owned, locked, ready, pre, analysis,
                    p.top, p.side, p.front, p.back, p.topElev, p.sideElev, p.topLayer, p.sideLayer, p.notes,
                    manual);
        }
    }

    public record OrderMeta(UUID id, UUID catalogId, String name, int price, long readyAtMs, long leftMs) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUUID(catalogId == null ? new UUID(0, 0) : catalogId);
            writeUtfClamped(buf, name, 48);
            buf.writeVarInt(Math.max(0, price));
            buf.writeLong(readyAtMs);
            buf.writeVarLong(Math.max(0, leftMs));
        }

        public static OrderMeta read(FriendlyByteBuf buf) {
            return new OrderMeta(buf.readUUID(), buf.readUUID(), buf.readUtf(48),
                    buf.readVarInt(), buf.readLong(), buf.readVarLong());
        }
    }

    public void write(FriendlyByteBuf buf) {
        writeUtfClamped(buf, playerName, 32);
        buf.writeVarInt(slotCap);
        buf.writeVarInt(vaultUsed);
        buf.writeLong(boundShipId);
        buf.writeLong(cooldownLeftMs);
        buf.writeLong(pendingBalance);
        buf.writeVarInt(invCheque);
        buf.writeBoolean(admin);
        buf.writeBoolean(boundLoaded);
        writeUtfClamped(buf, boundShipName, 48);
        writeUtfClamped(buf, boundDim, 96);
        buf.writeDouble(boundX);
        buf.writeDouble(boundY);
        buf.writeDouble(boundZ);
        buf.writeVarInt(Math.max(0, boundSizeX));
        buf.writeVarInt(Math.max(0, boundSizeY));
        buf.writeVarInt(Math.max(0, boundSizeZ));
        buf.writeLong(boundSinceMs);
        buf.writeVarInt(partners.size());
        for (String p : partners) writeUtfClamped(buf, p, 32);
        buf.writeVarInt(joinedShares.size());
        for (String j : joinedShares) writeUtfClamped(buf, j, 32);
        buf.writeVarInt(vault.size());
        for (VaultMeta v : vault) v.write(buf);
        buf.writeVarInt(Math.min(64, market.size()));
        for (int i = 0; i < Math.min(64, market.size()); i++) market.get(i).write(buf);
        buf.writeVarInt(Math.min(48, unclaimed.size()));
        for (int i = 0; i < Math.min(48, unclaimed.size()); i++) unclaimed.get(i).write(buf);
        buf.writeVarInt(Math.min(32, audit.size()));
        for (int i = 0; i < Math.min(32, audit.size()); i++) audit.get(i).write(buf);
        buf.writeBoolean(hasInsurance);
        writeUtfClamped(buf, insuranceName, 48);
        buf.writeVarInt(Math.max(0, insuranceBlocks));
        buf.writeVarInt(Math.max(0, insurancePremium));
        buf.writeLong(insuranceExpiresAt);
        buf.writeVarInt(Math.max(0, insuranceClaimsLeft));
        buf.writeVarInt(Math.min(ShipYardConfig.MAX_BOUND_SHIPS, boundShips.size()));
        for (int i = 0; i < Math.min(ShipYardConfig.MAX_BOUND_SHIPS, boundShips.size()); i++) {
            boundShips.get(i).write(buf);
        }
        buf.writeVarInt(Math.min(48, bureaus.size()));
        for (int i = 0; i < Math.min(48, bureaus.size()); i++) bureaus.get(i).write(buf);
        buf.writeUUID(viewedBureauId == null ? new UUID(0, 0) : viewedBureauId);
        buf.writeVarInt(Math.min(16, catalog.size()));
        for (int i = 0; i < Math.min(16, catalog.size()); i++) catalog.get(i).write(buf);
        buf.writeVarInt(Math.min(16, orders.size()));
        for (int i = 0; i < Math.min(16, orders.size()); i++) orders.get(i).write(buf);
        buf.writeVarInt(Math.min(64, unlocked.size()));
        for (int i = 0; i < Math.min(64, unlocked.size()); i++) buf.writeUUID(unlocked.get(i));
    }

    public static ShipYardSnapshot read(FriendlyByteBuf buf) {
        ShipYardSnapshot s = new ShipYardSnapshot();
        s.playerName = buf.readUtf(32);
        s.slotCap = buf.readVarInt();
        s.vaultUsed = buf.readVarInt();
        s.boundShipId = buf.readLong();
        s.cooldownLeftMs = buf.readLong();
        s.pendingBalance = buf.readLong();
        s.invCheque = buf.readVarInt();
        s.admin = buf.readBoolean();
        s.boundLoaded = buf.readBoolean();
        s.boundShipName = buf.readUtf(48);
        s.boundDim = buf.readUtf(96);
        s.boundX = buf.readDouble();
        s.boundY = buf.readDouble();
        s.boundZ = buf.readDouble();
        s.boundSizeX = buf.readVarInt();
        s.boundSizeY = buf.readVarInt();
        s.boundSizeZ = buf.readVarInt();
        s.boundSinceMs = buf.readLong();
        int pc = buf.readVarInt();
        for (int i = 0; i < pc; i++) s.partners.add(buf.readUtf(32));
        int jc = buf.readVarInt();
        for (int i = 0; i < jc; i++) s.joinedShares.add(buf.readUtf(32));
        int vc = buf.readVarInt();
        for (int i = 0; i < vc; i++) s.vault.add(VaultMeta.read(buf));
        int mc = buf.readVarInt();
        for (int i = 0; i < mc; i++) s.market.add(MarketMeta.read(buf));
        int uc = buf.readVarInt();
        for (int i = 0; i < uc; i++) s.unclaimed.add(UnclaimedMeta.read(buf));
        int ac = buf.readVarInt();
        for (int i = 0; i < ac; i++) s.audit.add(YardAuditEntry.read(buf));
        s.hasInsurance = buf.readBoolean();
        s.insuranceName = buf.readUtf(48);
        s.insuranceBlocks = buf.readVarInt();
        s.insurancePremium = buf.readVarInt();
        s.insuranceExpiresAt = buf.readLong();
        s.insuranceClaimsLeft = buf.readVarInt();
        int bc = buf.readVarInt();
        for (int i = 0; i < bc && i < 8; i++) {
            BoundMeta m = BoundMeta.read(buf);
            if (m != null && m.shipId() > 0) s.boundShips.add(m);
        }
        if (s.boundShipId == 0 && !s.boundShips.isEmpty()) {
            BoundMeta first = s.boundShips.get(0);
            s.boundShipId = first.shipId();
            s.boundLoaded = first.loaded();
            s.boundShipName = first.name();
            s.boundDim = first.dim();
            s.boundX = first.x();
            s.boundY = first.y();
            s.boundZ = first.z();
            s.boundSizeX = first.sizeX();
            s.boundSizeY = first.sizeY();
            s.boundSizeZ = first.sizeZ();
            s.boundSinceMs = first.sinceMs();
        }
        if (buf.isReadable()) {
            int bn = buf.readVarInt();
            for (int i = 0; i < bn && i < 48; i++) s.bureaus.add(BureauMeta.read(buf));
            s.viewedBureauId = buf.readUUID();
            int cn = buf.readVarInt();
            for (int i = 0; i < cn && i < 16; i++) s.catalog.add(CatalogMeta.read(buf));
            int on = buf.readVarInt();
            for (int i = 0; i < on && i < 16; i++) s.orders.add(OrderMeta.read(buf));
            int un = buf.readVarInt();
            for (int i = 0; i < un && i < 64; i++) s.unlocked.add(buf.readUUID());
        }
        return s;
    }
}
