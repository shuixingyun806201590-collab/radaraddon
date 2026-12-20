package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.network.BlueprintImportResultPacket;
import com.yourname.radaraddon.network.BlueprintTransferPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraftforge.network.PacketDistributor;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * 单人导出 / 进服上传审查 / 按港口价支付放出。
 */
public final class BlueprintImportOps {

    public static final int MAX_COMPRESSED = 8 * 1024 * 1024;
    public static final int CHUNK = 24 * 1024;
    public static final long UPLOAD_MS = 90_000L;
    public static final long QUOTE_MS = 10L * 60L * 1000L;
    public static final long RATE_MS = 8_000L;
    public static final double LIVE_RANGE = 192.0;
    /** 上传 NBT 解压后的记账上限（防 gzip 炸弹）；原 readCompressed 不限额。 */
    public static final long MAX_NBT_ACCOUNT = 256L << 20;

    private static final Map<UUID, UploadSess> UPLOADS = new ConcurrentHashMap<>();
    private static final Map<UUID, QuoteSess> QUOTES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_UPLOAD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_REVIEW = new ConcurrentHashMap<>();

    private BlueprintImportOps() {}

    public static String exportBound(ServerPlayer player, long shipId) {
        if (player == null) return "§c无效玩家";
        if (ArenaOps.blocksShipYard(player)) return "§c对战中禁用";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        ShipYardOps.touchOnline(player);
        ShipYardOps.healBinding(player.server, data, prof);
        long id = shipId;
        if (id <= 0) id = prof.primaryBoundId();
        if (!prof.isBound(id)) return "§c请先选中已绑定的船再导出";
        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, id);
        if (loc == null) {
            return "§c绑定船未加载，请先「去船上」再导出";
        }
        String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
        if (slug == null || slug.isBlank()) slug = "ship_" + id;
        AircraftBlueprint bp = FullShipIO.snapshotKeepItems(loc.level, loc.ship, slug);
        if (bp == null || bp.blocks.isEmpty()) return "§c导出捕获失败";
        AircraftBlueprint clean = BlueprintImportScan.sanitize(bp);
        if (clean == null) return "§c导出剥离失败";
        byte[] bytes;
        try {
            bytes = compress(clean.save());
        } catch (Exception e) {
            return "§c导出压缩失败";
        }
        if (bytes.length > MAX_COMPRESSED) {
            return "§c蓝图过大（" + bytes.length + " > " + MAX_COMPRESSED + "）";
        }
        BlueprintTransferPacket.sendDownload(player, clean.name, bytes);
        return "§a已导出「" + clean.name + "」 " + clean.blockCount + " 块 → 游戏目录 radaraddon/blueprints/";
    }

    /** HUD 对准船体导出：须能主张该船（绑定/港口认领/单人/OP）。 */
    public static String exportAimed(ServerPlayer player, long shipId) {
        VS2ShipOps.LocatedShip loc = locateLive(player, shipId);
        if (loc == null) return "§c没有对准已加载的船体";
        if (!canOwn(player, shipId)) return "§c不是你的船，无法导出（请先在 myship 绑定或认领）";
        String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
        if (slug == null || slug.isBlank()) slug = "ship_" + shipId;
        AircraftBlueprint bp = FullShipIO.snapshotKeepItems(loc.level, loc.ship, slug);
        if (bp == null || bp.blocks.isEmpty()) return "§c导出捕获失败";
        AircraftBlueprint clean = BlueprintImportScan.sanitize(bp);
        if (clean == null) return "§c导出剥离失败";
        byte[] bytes;
        try {
            bytes = compress(clean.save());
        } catch (Exception e) {
            return "§c导出压缩失败";
        }
        if (bytes.length > MAX_COMPRESSED) {
            return "§c蓝图过大（" + bytes.length + " > " + MAX_COMPRESSED + "）";
        }
        BlueprintTransferPacket.sendDownload(player, clean.name, bytes);
        return "§a已导出「" + clean.name + "」 " + clean.blockCount + " 块 → 游戏目录 radaraddon/blueprints/";
    }

    /** HUD 对准船体审查：快照 + 同一套上传扫描；自己的船通过则生成港口报价。 */
    public static void reviewLive(ServerPlayer player, long shipId) {
        reviewLive(player,shipId,false);
    }

    static void captureForFactory(ServerPlayer player,long shipId){
        if(!ShipYardPlayerAccess.mayUse(player) || !YardFactory.owns(player,shipId)){
            player.sendSystemMessage(Component.literal("§c请先在本世界绑定自己的载具"));return;
        }
        reviewLive(player,shipId,true);
    }

    private static void reviewLive(ServerPlayer player,long shipId,boolean factory) {
        if (player == null) return;
        if (ArenaOps.blocksShipYard(player)) {
            fail(player, "live", "对战中禁用");
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_REVIEW.get(player.getUUID());
        if (last != null && now - last < RATE_MS && !player.hasPermissions(2)) {
            fail(player, "live", "审查过快，请稍候");
            return;
        }
        VS2ShipOps.LocatedShip loc = locateLive(player, shipId);
        if (loc == null) {
            fail(player, "live", "没有对准已加载的船体，或离得太远");
            return;
        }
        // 快照会拆装襟翼/炮台（改动世界），必须先确认能主张该船
        if (!canOwn(player, shipId)) {
            fail(player, "live", "不是你的船，无法审查（请先在 myship 绑定或认领）");
            return;
        }
        LAST_REVIEW.put(player.getUUID(), now);
        String slug = VS2ReflectionHelper.getShipSlug(loc.ship);
        if (slug == null || slug.isBlank()) slug = "ship_" + shipId;
        player.displayClientMessage(Component.literal("§7正在快照审查 「" + slug + "」…"), true);
        AircraftBlueprint bp;
        try {
            bp = FullShipIO.snapshotKeepItems(loc.level, loc.ship, slug);
        } catch (Exception e) {
            fail(player, slug, "快照失败");
            return;
        }
        if (bp == null || bp.blocks.isEmpty()) {
            fail(player, slug, "快照为空");
            return;
        }
        if (bp.name == null || bp.name.isBlank()) bp.name = slug;
        BlueprintImportScan.Result scan = BlueprintImportScan.inspect(bp);
        boolean own = canOwn(player, shipId);
        if (!scan.passed) {
            String reasons = String.join("；", scan.reasons);
            if (own) reject(player, bp.name, reasons);
            else {
                player.displayClientMessage(Component.literal(
                        "§c审查不通过：「" + bp.name + "」 " + reasons), false);
            }
            sendResult(player, false, new UUID(0, 0), 0, bp.blockCount, bp.name, scan.reasons);
            return;
        }
        TaovHarborPriceLookup.Quote quote = TaovHarborPriceLookup.price(player, scan.billable);
        if (!quote.rejects.isEmpty() || quote.total <= 0) {
            String reasons = quote.rejects.isEmpty() ? "无法计价" : String.join("；", quote.rejects);
            if (own) reject(player, bp.name, reasons);
            sendResult(player, false, new UUID(0, 0), 0, bp.blockCount, bp.name,
                    quote.rejects.isEmpty() ? java.util.List.of("无法计价") : quote.rejects);
            return;
        }
        if (!own) {
            player.displayClientMessage(Component.literal(
                    "§e诊断通过 「" + bp.name + "」 " + bp.blockCount + " 块 · 约 "
                            + quote.total + " 券（不是你的船，未生成报价）"), false);
            sendResult(player, true, new UUID(0, 0), quote.total, bp.blockCount, bp.name,
                    java.util.List.of("诊断通过，绑定此船后才能支付放出"));
            return;
        }
        AircraftBlueprint clean = BlueprintImportScan.sanitize(bp);
        if(factory){
            ShipYardSavedData.get(player.server).factory.register(player,shipId,clean);
            return;
        }
        QuoteSess qs = new QuoteSess();
        qs.id = UUID.randomUUID();
        qs.bp = clean;
        qs.price = quote.total;
        qs.name = clean.name;
        qs.expires = System.currentTimeMillis() + QUOTE_MS;
        QUOTES.put(player.getUUID(), qs);
        player.displayClientMessage(Component.literal(
                "§a审查通过 「" + qs.name + "」 " + clean.blockCount + " 块 · 应付 §e"
                        + qs.price + " §a绿宝石券（行情锁定 10 分钟）"), false);
        com.yourname.radaraddon.debug.AgentDebugLog.op(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                "BlueprintImportOps.reviewLive", player,
                "§a审查通过 「" + qs.name + "」 " + clean.blockCount + " 块",
                "{\"quote\":\"" + qs.id + "\",\"price\":" + qs.price
                        + ",\"blocks\":" + clean.blockCount + ",\"ship\":" + shipId + "}");
        sendResult(player, true, qs.id, qs.price, clean.blockCount, qs.name, java.util.List.of());
    }

    private static boolean canOwn(ServerPlayer player, long shipId) {
        if (player == null || shipId <= 0) return false;
        if (player.hasPermissions(2) || player.server.isSingleplayer()) return true;
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        ShipYardOps.healBinding(player.server, data, prof);
        if (prof.isBound(shipId)) return true;
        java.util.UUID claim = data.worldClaims.get(shipId);
        return claim != null && claim.equals(player.getUUID());
    }

    private static VS2ShipOps.LocatedShip locateLive(ServerPlayer player, long shipId) {
        if (player == null || shipId <= 0) return null;
        if (ArenaOps.blocksShipYard(player)) return null;
        VS2ShipOps.LocatedShip loc = VS2ShipOps.findOnServer(player.server, shipId);
        if (loc == null || loc.ship == null || loc.level != player.serverLevel()) return null;
        if (!withinLiveRange(player, loc.ship)) return null;
        return loc;
    }

    private static boolean withinLiveRange(ServerPlayer player, Object ship) {
        net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(ship);
        net.minecraft.world.phys.Vec3 p = player.position();
        if (box != null) {
            if (box.contains(p)) return true;
            double cx = Math.max(box.minX, Math.min(p.x, box.maxX));
            double cy = Math.max(box.minY, Math.min(p.y, box.maxY));
            double cz = Math.max(box.minZ, Math.min(p.z, box.maxZ));
            return p.distanceToSqr(cx, cy, cz) <= LIVE_RANGE * LIVE_RANGE;
        }
        net.minecraft.world.phys.Vec3 c = VS2ReflectionHelper.getShipPos(ship);
        return c != null && c.distanceToSqr(p) <= LIVE_RANGE * LIVE_RANGE;
    }

    public static void beginUpload(ServerPlayer player, String name, int size, int chunks, String sha) {
        if (player == null) return;
        if (ArenaOps.blocksShipYard(player)) {
            fail(player, name, "对战中禁用");
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_UPLOAD.get(player.getUUID());
        if (last != null && now - last < RATE_MS && !player.hasPermissions(2)) {
            fail(player, name, "上传过快，请稍候");
            return;
        }
        if (size <= 0 || size > MAX_COMPRESSED || chunks <= 0 || chunks > (MAX_COMPRESSED / CHUNK) + 4) {
            fail(player, name, "体积不合法");
            return;
        }
        UploadSess s = new UploadSess();
        s.name = name == null || name.isBlank() ? "upload" : name;
        s.size = size;
        s.chunks = chunks;
        s.sha = sha == null ? "" : sha.toLowerCase();
        s.parts = new byte[chunks][];
        s.started = now;
        UPLOADS.put(player.getUUID(), s);
        com.yourname.radaraddon.debug.AgentDebugLog.info(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                "BlueprintImportOps.beginUpload",
                "upload begin " + s.name,
                "{\"player\":" + com.yourname.radaraddon.debug.AgentDebugLog.playerJson(player)
                        + ",\"size\":" + size + ",\"chunks\":" + chunks + "}");
    }

    public static void addChunk(ServerPlayer player, int index, byte[] payload) {
        if (player == null) return;
        UploadSess s = UPLOADS.get(player.getUUID());
        if (s == null) return;
        if (System.currentTimeMillis() - s.started > UPLOAD_MS) {
            UPLOADS.remove(player.getUUID());
            fail(player, s.name, "上传超时");
            return;
        }
        if (index < 0 || index >= s.chunks || payload == null) return;
        if (payload.length > CHUNK + 64) {
            UPLOADS.remove(player.getUUID());
            fail(player, s.name, "分片过大");
            return;
        }
        s.parts[index] = payload;
    }

    public static void finishUpload(ServerPlayer player) {
        if (player == null) return;
        UploadSess s = UPLOADS.remove(player.getUUID());
        if (s == null) {
            fail(player, "?", "没有进行中的上传");
            return;
        }
        LAST_UPLOAD.put(player.getUUID(), System.currentTimeMillis());
        ByteArrayOutputStream bos = new ByteArrayOutputStream(s.size);
        int got = 0;
        for (int i = 0; i < s.chunks; i++) {
            if (s.parts[i] == null) {
                fail(player, s.name, "缺分片 " + i);
                return;
            }
            try {
                bos.write(s.parts[i]);
            } catch (Exception e) {
                fail(player, s.name, "拼接失败");
                return;
            }
            got += s.parts[i].length;
        }
        if (got != s.size) {
            fail(player, s.name, "大小不符 " + got + "/" + s.size);
            return;
        }
        byte[] raw = bos.toByteArray();
        if (!s.sha.isEmpty() && !s.sha.equals(sha256(raw))) {
            reject(player, s.name, "校验失败（文件被改）");
            return;
        }
        CompoundTag tag;
        try {
            tag = readCompressedLimited(raw);
        } catch (Exception e) {
            reject(player, s.name, "无法读取 NBT");
            return;
        }
        AircraftBlueprint bp = AircraftBlueprint.load(tag);
        if (bp == null) {
            reject(player, s.name, "蓝图解析失败");
            return;
        }
        if (bp.name == null || bp.name.isBlank()) bp.name = s.name;
        BlueprintImportScan.Result scan = BlueprintImportScan.inspect(bp);
        if (!scan.passed) {
            String reasons = String.join("；", scan.reasons);
            reject(player, bp.name, reasons);
            sendResult(player, false, new UUID(0, 0), 0, bp.blockCount, bp.name, scan.reasons);
            return;
        }
        TaovHarborPriceLookup.Quote quote = TaovHarborPriceLookup.price(player, scan.billable);
        if (!quote.rejects.isEmpty() || quote.total <= 0) {
            String reasons = quote.rejects.isEmpty() ? "无法计价" : String.join("；", quote.rejects);
            reject(player, bp.name, reasons);
            sendResult(player, false, new UUID(0, 0), 0, bp.blockCount, bp.name, quote.rejects);
            return;
        }
        AircraftBlueprint clean = BlueprintImportScan.sanitize(bp);
        QuoteSess qs = new QuoteSess();
        qs.id = UUID.randomUUID();
        qs.bp = clean;
        qs.price = quote.total;
        qs.name = clean.name;
        qs.expires = System.currentTimeMillis() + QUOTE_MS;
        QUOTES.put(player.getUUID(), qs);
        player.displayClientMessage(Component.literal(
                "§a审查通过 「" + qs.name + "」 " + clean.blockCount + " 块 · 应付 §e"
                        + qs.price + " §a绿宝石券（行情锁定 10 分钟）"), false);
        com.yourname.radaraddon.debug.AgentDebugLog.op(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                "BlueprintImportOps.finishUpload", player,
                "§a审查通过 「" + qs.name + "」 " + clean.blockCount + " 块",
                "{\"quote\":\"" + qs.id + "\",\"price\":" + qs.price
                        + ",\"blocks\":" + clean.blockCount + "}");
        sendResult(player, true, qs.id, qs.price, clean.blockCount, qs.name, java.util.List.of());
    }

    public static String pay(ServerPlayer player, UUID quoteId) {
        if (player == null) return "§c无效玩家";
        if (ArenaOps.blocksShipYard(player)) return "§c对战中禁用";
        QuoteSess qs = QUOTES.get(player.getUUID());
        if (qs == null || qs.bp == null) return "§c没有通过审查的报价，请先上传蓝图";
        if (quoteId != null && quoteId.getMostSignificantBits() != 0 && !qs.id.equals(quoteId)) {
            return "§c报价已过期，请重新上传";
        }
        if (System.currentTimeMillis() > qs.expires) {
            QUOTES.remove(player.getUUID());
            return "§c报价已过期（行情锁定 10 分钟），请重新上传";
        }
        if (!ChequeCurrency.itemsPresent()) return "§c未安装绿宝石券（taov_core:emerald_cheque）";
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        PlayerYardProfile prof = data.profile(player.getUUID());
        ShipYardOps.touchOnline(player);
        if (!prof.canBindMore()) {
            return "§c世界绑定已满，请先入库或解绑一艘再放出";
        }
        int have = ChequeCurrency.balanceInInventory(player.getInventory());
        if (have < qs.price) {
            return "§c绿宝石券不足：需要 " + qs.price + "，背包 " + have
                    + "（可用绿宝石券捆，1捆=9张）";
        }
        if (!ChequeCurrency.tryTake(player, qs.price)) {
            return "§c扣款失败";
        }
        ServerLevel level = player.serverLevel();
        BlockPos origin = FullShipIO.originAbovePlayer(player.position(), qs.bp, level);
        Object ship = FullShipIO.deployKeepItems(level, qs.bp, origin, Rotation.NONE);
        if (ship == null) {
            ChequeCurrency.giveChequePoints(player, qs.price);
            return "§c放出失败，已退回 " + qs.price + " 券";
        }
        long newId = VS2ReflectionHelper.getShipId(ship);
        String name = qs.bp.name;
        if (name != null && !name.isBlank()) {
            VS2ShipOps.renameShip(ship, name);
        }
        prof.addBound(newId);
        data.worldClaims.put(newId, player.getUUID());
        data.unclaimedSeenSince.remove(newId);
        data.appendImportAudit(BlueprintImportAuditEntry.deploy(player, qs.name, qs.price, newId));
        data.setDirty();
        QUOTES.remove(player.getUUID());
        return "§a已支付 " + qs.price + " 券放出 #" + newId + " 「" + qs.name + "」";
    }

    /** Copy of the last passed scan, still valid for 设计局提交（不消耗报价）。 */
    public static AircraftBlueprint peekQuotedBlueprint(ServerPlayer player) {
        if (player == null) return null;
        QuoteSess qs = QUOTES.get(player.getUUID());
        if (qs == null || qs.bp == null) return null;
        if (System.currentTimeMillis() > qs.expires) {
            QUOTES.remove(player.getUUID());
            return null;
        }
        return qs.bp;
    }

    public static java.util.List<String> vsphysLines(net.minecraft.server.MinecraftServer server, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (server == null) return out;
        ShipYardSavedData data = ShipYardSavedData.get(server);
        data.pruneImportAudit(System.currentTimeMillis());
        int n = 0;
        for (BlueprintImportAuditEntry e : data.importAudit) {
            if (e == null) continue;
            out.add(e.vsphysLine());
            if (++n >= max) break;
        }
        return out;
    }

    private static void reject(ServerPlayer player, String bpName, String reasons) {
        ShipYardSavedData data = ShipYardSavedData.get(player.server);
        data.appendImportAudit(BlueprintImportAuditEntry.reject(player, bpName, reasons));
        data.setDirty();
        player.displayClientMessage(Component.literal("§c蓝图审查不通过：「" + bpName + "」 " + reasons), false);
        player.displayClientMessage(Component.literal("§7已记入 /vsphys imports（OP）"), false);
        com.yourname.radaraddon.debug.AgentDebugLog.op(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                "BlueprintImportOps.reject", player,
                "§c蓝图审查不通过：「" + bpName + "」 " + reasons,
                "{\"name\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(bpName) + "\"}");
    }

    private static void fail(ServerPlayer player, String name, String msg) {
        player.displayClientMessage(Component.literal("§c上传失败：" + msg), false);
        sendResult(player, false, new UUID(0, 0), 0, 0, name, java.util.List.of(msg));
        com.yourname.radaraddon.debug.AgentDebugLog.op(
                com.yourname.radaraddon.debug.AgentDebugLog.CAT_BLUEPRINT,
                "BlueprintImportOps.fail", player,
                "§c上传失败：" + msg,
                "{\"name\":\"" + com.yourname.radaraddon.debug.AgentDebugLog.esc(name) + "\"}");
    }

    private static void sendResult(ServerPlayer player, boolean ok, UUID quoteId, int price,
                                   int blocks, String name, java.util.List<String> reasons) {
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.PLAYER.with(() -> player),
                new BlueprintImportResultPacket(ok, quoteId, price, blocks, name, reasons));
    }

    /** 与 {@link NbtIo#readCompressed} 同格式，但带记账上限，超限抛异常。 */
    private static CompoundTag readCompressedLimited(byte[] raw) throws java.io.IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(new ByteArrayInputStream(raw))))) {
            return NbtIo.read(in, new NbtAccounter(MAX_NBT_ACCOUNT));
        }
    }

    /** 玩家下线：丢弃其上传中/报价中的大蓝图。 */
    public static void forgetPlayer(UUID playerId) {
        if (playerId == null) return;
        UPLOADS.remove(playerId);
        QUOTES.remove(playerId);
    }

    /** 服务端停止：单人切换存档时不得带走上一个世界的报价。 */
    public static void clearAll() {
        UPLOADS.clear();
        QUOTES.clear();
        LAST_UPLOAD.clear();
        LAST_REVIEW.clear();
    }

    public static byte[] compress(CompoundTag tag) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bos);
        return bos.toByteArray();
    }

    public static String sha256(byte[] data) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            return "";
        }
    }

    private static final class UploadSess {
        String name;
        int size;
        int chunks;
        String sha;
        byte[][] parts;
        long started;
    }

    private static final class QuoteSess {
        UUID id;
        AircraftBlueprint bp;
        int price;
        String name;
        long expires;
    }
}
