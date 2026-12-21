package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** 蓝图上传审查记录，OP 用 /vsphys imports 查看，保留约 7 天。 */
public final class BlueprintImportAuditEntry {

    public static final long KEEP_MS = 7L * 24L * 60L * 60L * 1000L;
    public static final int MAX_KEEP = 128;

    public final long atMs;
    public final BlueprintImportAuditKind kind;
    public final UUID playerId;
    public final String playerName;
    public final String bpName;
    public final String detail;
    public final int price;
    public final long shipId;

    public BlueprintImportAuditEntry(long atMs, BlueprintImportAuditKind kind, UUID playerId, String playerName,
                                     String bpName, String detail, int price, long shipId) {
        this.atMs = atMs;
        this.kind = kind == null ? BlueprintImportAuditKind.REJECT : kind;
        this.playerId = playerId == null ? new UUID(0, 0) : playerId;
        this.playerName = playerName == null || playerName.isBlank() ? "?" : playerName;
        this.bpName = bpName == null || bpName.isBlank() ? "?" : bpName;
        this.detail = detail == null ? "" : detail;
        this.price = price;
        this.shipId = shipId;
    }

    public static BlueprintImportAuditEntry reject(ServerPlayer player, String bpName, String reasons) {
        return new BlueprintImportAuditEntry(
                System.currentTimeMillis(), BlueprintImportAuditKind.REJECT,
                player.getUUID(), player.getGameProfile().getName(),
                bpName, reasons, 0, -1L);
    }

    public static BlueprintImportAuditEntry deploy(ServerPlayer player, String bpName, int price, long shipId) {
        return new BlueprintImportAuditEntry(
                System.currentTimeMillis(), BlueprintImportAuditKind.DEPLOY,
                player.getUUID(), player.getGameProfile().getName(),
                bpName, "支付放出 " + price + " 券", price, shipId);
    }

    public boolean expired(long now) {
        return now >= atMs + KEEP_MS;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("at", atMs);
        t.putString("k", kind.name());
        t.putUUID("pid", playerId);
        t.putString("who", playerName);
        t.putString("bp", bpName);
        t.putString("det", detail.length() > 240 ? detail.substring(0, 240) : detail);
        t.putInt("price", price);
        t.putLong("ship", shipId);
        return t;
    }

    public static BlueprintImportAuditEntry load(CompoundTag t) {
        if (t == null || t.isEmpty()) return null;
        BlueprintImportAuditKind k = BlueprintImportAuditKind.REJECT;
        try {
            k = BlueprintImportAuditKind.valueOf(t.getString("k"));
        } catch (Exception ignored) {}
        UUID pid = t.hasUUID("pid") ? t.getUUID("pid") : new UUID(0, 0);
        return new BlueprintImportAuditEntry(
                t.getLong("at"), k, pid, t.getString("who"),
                t.getString("bp"), t.getString("det"), t.getInt("price"), t.getLong("ship"));
    }

    public String vsphysLine() {
        String when = String.format("%tF %<tT", atMs);
        String tag = kind == BlueprintImportAuditKind.REJECT ? "§c拒" : kind == BlueprintImportAuditKind.PRODUCTION ? "§b制" : "§a放";
        String extra = kind == BlueprintImportAuditKind.DEPLOY ? (" #" + shipId + " " + price + "券") : (" " + detail + (price > 0 ? " " + price + "券" : ""));
        return "§7" + when + " " + tag + " §f" + playerName + " §e「" + bpName + "」§7" + extra;
    }
}
