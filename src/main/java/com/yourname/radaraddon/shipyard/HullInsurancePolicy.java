package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/** 玩家船体保险：空仓冻结蓝图 + 到期 + 剩余理赔次数 + 投保船的去向追踪。 */
public final class HullInsurancePolicy {

    public final UUID policyId;
    public String shipName;
    public int blocks;
    public int premium;
    public long boughtAtMs;
    public long expiresAtMs;
    public int claimsLeft;
    public AircraftBlueprint blueprint;

    /** 现在追踪的保管记录 storageId；船在世界上时为 null。存档键 {@code sid}。 */
    public UUID storageId;
    /** 现在追踪的世界船 id；不在世界上时为 0。存档键 {@code live}。 */
    public long liveShipId;
    /** 追踪的船被本模组删掉且没有被重新绑定。存档键 {@code gone}。 */
    public boolean gone;
    /** 追踪的船被外人打碎的方块累计数。存档键 {@code fblk}。 */
    public int foreignBlocks;
    /** 追踪的船被自己人亲手拆走的方块累计数。存档键 {@code sblk}。 */
    public int selfBlocks;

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
        if (storageId != null) t.putUUID("sid", storageId);
        t.putLong("live", liveShipId);
        t.putBoolean("gone", gone);
        t.putInt("fblk", foreignBlocks);
        t.putInt("sblk", selfBlocks);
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
        // 旧档没有这 5 个键：缺省为 null/0/false/0/0，理赔时按旧保单处理。
        p.storageId = t.hasUUID("sid") ? t.getUUID("sid") : null;
        p.liveShipId = t.getLong("live");
        p.gone = t.getBoolean("gone");
        p.foreignBlocks = t.getInt("fblk");
        p.selfBlocks = t.getInt("sblk");
        return p;
    }
}
