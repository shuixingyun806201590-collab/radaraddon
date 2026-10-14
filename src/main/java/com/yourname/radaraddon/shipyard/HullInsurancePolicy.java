package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/** 玩家船体保险：空仓冻结蓝图 + 到期 + 剩余理赔次数。 */
public final class HullInsurancePolicy {

    public final UUID policyId;
    public String shipName;
    public int blocks;
    public int premium;
    public long boughtAtMs;
    public long expiresAtMs;
    public int claimsLeft;
    public AircraftBlueprint blueprint;
    /** 投保时的保管记录；缺省为零 UUID（旧保单）。 */
    public UUID storageId;
    /** 该保管船出库后的世界船 ID；0 = 未出库或未知。 */
    public long liveShipId;

    public HullInsurancePolicy(UUID policyId) {
        this.policyId = policyId == null ? UUID.randomUUID() : policyId;
    }

    public boolean isActive(long now) {
        return claimsLeft > 0 && now < expiresAtMs && blueprint != null && !blueprint.blocks.isEmpty();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", policyId);
        t.putString("name", shipName == null ? "" : shipName);
        t.putInt("blocks", blocks);
        t.putInt("prem", premium);
        t.putLong("at", boughtAtMs);
        t.putLong("exp", expiresAtMs);
        t.putInt("claims", claimsLeft);
        if (storageId != null && (storageId.getMostSignificantBits() != 0 || storageId.getLeastSignificantBits() != 0)) {
            t.putUUID("sid", storageId);
        }
        if (liveShipId != 0) t.putLong("live", liveShipId);
        if (blueprint != null) t.put("bp", blueprint.save());
        return t;
    }

    public static HullInsurancePolicy load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        HullInsurancePolicy p = new HullInsurancePolicy(t.getUUID("id"));
        p.shipName = t.getString("name");
        p.blocks = t.getInt("blocks");
        p.premium = t.getInt("prem");
        p.boughtAtMs = t.getLong("at");
        p.expiresAtMs = t.getLong("exp");
        p.claimsLeft = t.getInt("claims");
        if (t.hasUUID("sid")) p.storageId = t.getUUID("sid");
        if (t.contains("live")) p.liveShipId = t.getLong("live");
        if (t.contains("bp", Tag.TAG_COMPOUND)) {
            p.blueprint = AircraftBlueprint.load(t.getCompound("bp"));
        }
        return p;
    }
}
