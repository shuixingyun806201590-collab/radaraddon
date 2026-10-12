package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** 无人认领回收站条目 */
public final class UnclaimedShipRecord {

    public final UUID id;
    public AircraftBlueprint blueprint;
    public long reclaimedAtMs;
    public String reason;
    public String formerOwnerName;
    public UUID formerOwnerId;
    public String nearestPlayerName;
    public UUID nearestPlayerId;
    /** 回收时与近邻玩家的距离（米/格）；未知为 -1 */
    public double nearestPlayerDist = -1;
    /** 回收时最后世界坐标（无则 NaN） */
    public double lastX = Double.NaN;
    public double lastY = Double.NaN;
    public double lastZ = Double.NaN;
    /** 维度 id，如 minecraft:overworld；无则 "-" */
    public String lastDim = "-";

    public UnclaimedShipRecord(UUID id, AircraftBlueprint bp, String reason) {
        this.id = id == null ? UUID.randomUUID() : id;
        this.blueprint = bp;
        this.reason = reason == null ? "" : reason;
        this.reclaimedAtMs = System.currentTimeMillis();
    }

    public void setLastPos(Vec3 pos, ResourceKey<Level> dim) {
        if (pos != null) {
            lastX = pos.x;
            lastY = pos.y;
            lastZ = pos.z;
        }
        lastDim = dim == null ? "-" : dim.location().toString();
    }

    public void setLastPos(double x, double y, double z, String dim) {
        lastX = x;
        lastY = y;
        lastZ = z;
        lastDim = dim == null || dim.isEmpty() ? "-" : dim;
    }

    public boolean hasLastPos() {
        return !Double.isNaN(lastX) && !Double.isNaN(lastY) && !Double.isNaN(lastZ);
    }

    /** 单行坐标展示，供 GUI / 网络 */
    public String lastPosLabel() {
        if (!hasLastPos()) return "-";
        return String.format("%.0f, %.0f, %.0f @ %s", lastX, lastY, lastZ, lastDim == null ? "-" : lastDim);
    }

    /** GUI 近邻展示：名 · Xm */
    public String nearestLabel() {
        String n = nearestPlayerName == null || nearestPlayerName.isEmpty() ? "-" : nearestPlayerName;
        if (nearestPlayerDist < 0 || "-".equals(n)) return n;
        return n + " · " + Math.round(nearestPlayerDist) + "m";
    }

    public long expiresAtMs() {
        return reclaimedAtMs + ShipYardConfig.UNCLAIMED_KEEP_MS;
    }

    public boolean expired(long now) {
        return now >= expiresAtMs();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putLong("at", reclaimedAtMs);
        t.putString("reason", reason);
        if (formerOwnerName != null) t.putString("formerName", formerOwnerName);
        if (formerOwnerId != null) t.putUUID("formerId", formerOwnerId);
        if (nearestPlayerName != null) t.putString("nearName", nearestPlayerName);
        if (nearestPlayerId != null) t.putUUID("nearId", nearestPlayerId);
        if (nearestPlayerDist >= 0) t.putDouble("nearDist", nearestPlayerDist);
        if (hasLastPos()) {
            t.putDouble("lx", lastX);
            t.putDouble("ly", lastY);
            t.putDouble("lz", lastZ);
        }
        if (lastDim != null && !lastDim.isEmpty() && !"-".equals(lastDim)) {
            t.putString("ldim", lastDim);
        }
        if (blueprint != null) t.put("bp", blueprint.save());
        return t;
    }

    public static UnclaimedShipRecord load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        AircraftBlueprint bp = t.contains("bp", Tag.TAG_COMPOUND)
                ? AircraftBlueprint.load(t.getCompound("bp")) : null;
        if (bp == null) return null;
        UnclaimedShipRecord r = new UnclaimedShipRecord(t.getUUID("id"), bp, t.getString("reason"));
        r.reclaimedAtMs = t.getLong("at");
        if (t.contains("formerName")) r.formerOwnerName = t.getString("formerName");
        if (t.hasUUID("formerId")) r.formerOwnerId = t.getUUID("formerId");
        if (t.contains("nearName")) r.nearestPlayerName = t.getString("nearName");
        if (t.hasUUID("nearId")) r.nearestPlayerId = t.getUUID("nearId");
        if (t.contains("nearDist")) r.nearestPlayerDist = t.getDouble("nearDist");
        if (t.contains("lx") && t.contains("ly") && t.contains("lz")) {
            r.lastX = t.getDouble("lx");
            r.lastY = t.getDouble("ly");
            r.lastZ = t.getDouble("lz");
        }
        if (t.contains("ldim")) r.lastDim = t.getString("ldim");
        return r;
    }

    public CompoundTag saveMeta() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putLong("at", reclaimedAtMs);
        t.putLong("exp", expiresAtMs());
        t.putString("reason", reason);
        t.putString("formerName", formerOwnerName == null ? "-" : formerOwnerName);
        t.putString("nearName", nearestPlayerName == null ? "-" : nearestPlayerName);
        if (nearestPlayerDist >= 0) t.putDouble("nearDist", nearestPlayerDist);
        t.putString("name", blueprint == null ? "?" : blueprint.name);
        t.putInt("blocks", blueprint == null ? 0 : blueprint.blockCount);
        t.putString("lastPos", lastPosLabel());
        return t;
    }
}
