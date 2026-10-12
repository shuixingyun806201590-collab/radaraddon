package com.yourname.radaraddon.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** 回收站公开操作记录（放出/删除），保留 7 天。 */
public final class RecycleBinAuditEntry {

    public static final long KEEP_MS = 7L * 24L * 60L * 60L * 1000L;

    public enum Action {
        DEPLOY, DELETE
    }

    public final UUID actorId;
    public final String actorName;
    public final Action action;
    public final UUID blueprintId;
    public final String shipName;
    public final long atMs;
    /** 维度 id，如 minecraft:overworld；DELETE 可为 "-" */
    public final String dim;
    public final double x;
    public final double y;
    public final double z;
    /** DEPLOY 成功后的 VS shipId；无则 -1 */
    public final long newShipId;

    public RecycleBinAuditEntry(UUID actorId, String actorName, Action action, UUID blueprintId,
                                String shipName, long atMs, String dim, double x, double y, double z,
                                long newShipId) {
        this.actorId = actorId == null ? new UUID(0, 0) : actorId;
        this.actorName = actorName == null || actorName.isEmpty() ? "?" : actorName;
        this.action = action == null ? Action.DELETE : action;
        this.blueprintId = blueprintId == null ? new UUID(0, 0) : blueprintId;
        this.shipName = shipName == null || shipName.isEmpty() ? "?" : shipName;
        this.atMs = atMs;
        this.dim = dim == null || dim.isEmpty() ? "-" : dim;
        this.x = x;
        this.y = y;
        this.z = z;
        this.newShipId = newShipId;
    }

    public static RecycleBinAuditEntry deploy(ServerPlayer actor, UnclaimedShipRecord u,
                                               BlockPos origin, ResourceKey<Level> dimKey, long newShipId) {
        String dim = dimKey == null ? "-" : dimKey.location().toString();
        String name = u.blueprint == null ? "?" : u.blueprint.name;
        return new RecycleBinAuditEntry(
                actor.getUUID(),
                actor.getGameProfile().getName(),
                Action.DEPLOY,
                u.id,
                name,
                System.currentTimeMillis(),
                dim,
                origin.getX() + 0.5,
                origin.getY(),
                origin.getZ() + 0.5,
                newShipId);
    }

    public static RecycleBinAuditEntry delete(ServerPlayer actor, UnclaimedShipRecord u) {
        String name = u.blueprint == null ? "?" : u.blueprint.name;
        return new RecycleBinAuditEntry(
                actor.getUUID(),
                actor.getGameProfile().getName(),
                Action.DELETE,
                u.id,
                name,
                System.currentTimeMillis(),
                "-",
                Double.NaN,
                Double.NaN,
                Double.NaN,
                -1L);
    }

    public boolean expired(long now) {
        return now >= atMs + KEEP_MS;
    }

    public boolean hasPos() {
        return !Double.isNaN(x) && !Double.isNaN(y) && !Double.isNaN(z);
    }

    public String posLabel() {
        if (!hasPos()) return "-";
        return String.format("%.0f, %.0f, %.0f @ %s", x, y, z, dim);
    }

    public String actionLabel() {
        return action == Action.DEPLOY ? "放出" : "删除";
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("actor", actorId);
        t.putString("actorName", actorName);
        t.putString("action", action.name());
        t.putUUID("bp", blueprintId);
        t.putString("ship", shipName);
        t.putLong("at", atMs);
        t.putString("dim", dim);
        if (hasPos()) {
            t.putDouble("x", x);
            t.putDouble("y", y);
            t.putDouble("z", z);
        }
        t.putLong("newShip", newShipId);
        return t;
    }

    public static RecycleBinAuditEntry load(CompoundTag t) {
        if (t == null || !t.hasUUID("actor")) return null;
        Action act;
        try {
            act = Action.valueOf(t.getString("action"));
        } catch (Exception e) {
            act = Action.DELETE;
        }
        double x = t.contains("x") ? t.getDouble("x") : Double.NaN;
        double y = t.contains("y") ? t.getDouble("y") : Double.NaN;
        double z = t.contains("z") ? t.getDouble("z") : Double.NaN;
        UUID bp = t.hasUUID("bp") ? t.getUUID("bp") : new UUID(0, 0);
        return new RecycleBinAuditEntry(
                t.getUUID("actor"),
                t.getString("actorName"),
                act,
                bp,
                t.getString("ship"),
                t.getLong("at"),
                t.getString("dim"),
                x, y, z,
                t.contains("newShip") ? t.getLong("newShip") : -1L);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(actorId);
        buf.writeUtf(actorName, 32);
        buf.writeEnum(action);
        buf.writeUUID(blueprintId);
        buf.writeUtf(shipName, 64);
        buf.writeLong(atMs);
        buf.writeUtf(dim, 128);
        buf.writeBoolean(hasPos());
        if (hasPos()) {
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
        }
        buf.writeLong(newShipId);
    }

    public static RecycleBinAuditEntry read(FriendlyByteBuf buf) {
        UUID actorId = buf.readUUID();
        String actorName = buf.readUtf(32);
        Action action = buf.readEnum(Action.class);
        UUID bp = buf.readUUID();
        String ship = buf.readUtf(64);
        long at = buf.readLong();
        String dim = buf.readUtf(128);
        boolean has = buf.readBoolean();
        double x = Double.NaN, y = Double.NaN, z = Double.NaN;
        if (has) {
            x = buf.readDouble();
            y = buf.readDouble();
            z = buf.readDouble();
        }
        long newShip = buf.readLong();
        return new RecycleBinAuditEntry(actorId, actorName, action, bp, ship, at, dim, x, y, z, newShip);
    }
}
