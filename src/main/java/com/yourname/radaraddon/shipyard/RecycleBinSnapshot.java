package com.yourname.radaraddon.shipyard;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** 无人认领回收站专用快照（与 /myship 分离） */
public final class RecycleBinSnapshot {

    /** 放出/删除：所有玩家可用 */
    public boolean canManage = true;
    /** 24h 无人认领自动回收开关状态 */
    public boolean autoReclaimEnabled = false;
    /** 是否可切换自动回收（OP） */
    public boolean canToggleAutoReclaim;
    public int total;
    public final List<ShipYardSnapshot.UnclaimedMeta> entries = new ArrayList<>();
    /** 公开操作记录（7 天内，最多 64 条） */
    public final List<RecycleBinAuditEntry> audit = new ArrayList<>();
    /** 清扫掉落物（10 分钟过期，全员可取） */
    public final List<com.yourname.radaraddon.ops.RecycleSweepItem> sweepItems = new ArrayList<>();

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(canManage);
        buf.writeBoolean(autoReclaimEnabled);
        buf.writeBoolean(canToggleAutoReclaim);
        buf.writeVarInt(total);
        int n = Math.min(64, entries.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) entries.get(i).write(buf);
        int a = Math.min(64, audit.size());
        buf.writeVarInt(a);
        for (int i = 0; i < a; i++) audit.get(i).write(buf);
        int si = Math.min(64, sweepItems.size());
        buf.writeVarInt(si);
        for (int i = 0; i < si; i++) sweepItems.get(i).writeMeta(buf);
    }

    public static RecycleBinSnapshot read(FriendlyByteBuf buf) {
        RecycleBinSnapshot s = new RecycleBinSnapshot();
        s.canManage = buf.readBoolean();
        s.autoReclaimEnabled = buf.readBoolean();
        s.canToggleAutoReclaim = buf.readBoolean();
        s.total = buf.readVarInt();
        int n = buf.readVarInt();
        for (int i = 0; i < n; i++) s.entries.add(ShipYardSnapshot.UnclaimedMeta.read(buf));
        if (buf.isReadable()) {
            int a = buf.readVarInt();
            for (int i = 0; i < a; i++) s.audit.add(RecycleBinAuditEntry.read(buf));
        }
        if (buf.isReadable()) {
            int si = buf.readVarInt();
            for (int i = 0; i < si; i++) {
                s.sweepItems.add(com.yourname.radaraddon.ops.RecycleSweepItem.readMeta(buf));
            }
        }
        return s;
    }

    public static RecycleBinSnapshot build(ServerPlayer player) {
        return build(player.server, player.hasPermissions(2));
    }

    public static RecycleBinSnapshot build(MinecraftServer server, boolean canToggle) {
        ShipYardSavedData data = ShipYardSavedData.get(server);
        data.pruneRecycleAudit(System.currentTimeMillis());
        RecycleBinSnapshot s = new RecycleBinSnapshot();
        s.canManage = true;
        s.autoReclaimEnabled = data.autoReclaimUnclaimedWorld;
        s.canToggleAutoReclaim = canToggle;
        s.total = data.unclaimed.size();
        for (UnclaimedShipRecord u : data.unclaimed) {
            ShipYardPreviewData pv = ShipYardPreviewData.metaOnly(u.blueprint);
            int sx = u.blueprint == null ? 0 : u.blueprint.sizeX;
            int sy = u.blueprint == null ? 0 : u.blueprint.sizeY;
            int sz = u.blueprint == null ? 0 : u.blueprint.sizeZ;
            s.entries.add(new ShipYardSnapshot.UnclaimedMeta(
                    u.id,
                    u.blueprint == null ? "?" : u.blueprint.name,
                    u.blueprint == null ? 0 : u.blueprint.blockCount,
                    u.reason,
                    u.formerOwnerName == null ? "-" : u.formerOwnerName,
                    u.nearestLabel(),
                    u.reclaimedAtMs,
                    u.expiresAtMs(),
                    u.lastPosLabel(),
                    sx, sy, sz, pv.analysis,
                    pv.top, pv.side, pv.front, pv.back,
                    pv.topElev, pv.sideElev, pv.topLayer, pv.sideLayer, pv.notes));
            if (s.entries.size() >= 64) break;
        }
        for (RecycleBinAuditEntry e : data.recycleAudit) {
            s.audit.add(e);
            if (s.audit.size() >= 64) break;
        }
        try {
            var ops = com.yourname.radaraddon.ops.ServerOpsSavedData.get(server);
            long now = System.currentTimeMillis();
            ops.pruneSweepItems(now);
            for (var it : ops.sweepItems) {
                s.sweepItems.add(it);
                if (s.sweepItems.size() >= 64) break;
            }
        } catch (Exception ignored) {}
        return s;
    }
}
