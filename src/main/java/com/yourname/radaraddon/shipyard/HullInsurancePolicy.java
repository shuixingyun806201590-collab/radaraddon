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
    /** 投保时的保管记录 ID（NBT "src"）；旧保单没有 → 拒绝理赔。 */
    public UUID sourceStorageId;
    /** 该记录出库后的世界船 ID（NBT "live"）；0 = 未出库或已入库/回收/解绑脱钩。 */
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
        if (blueprint != null) t.put("bp", blueprint.save());
        if (sourceStorageId != null) t.putUUID("src", sourceStorageId);
        if (liveShipId != 0) t.putLong("live", liveShipId);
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
        if (t.contains("bp", Tag.TAG_COMPOUND)) {
            p.blueprint = AircraftBlueprint.load(t.getCompound("bp"));
        }
        if (t.hasUUID("src")) p.sourceStorageId = t.getUUID("src");
        p.liveShipId = t.getLong("live");
        return p;
    }
}
