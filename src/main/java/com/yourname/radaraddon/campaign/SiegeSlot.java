package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/**
 * 波次防守的一个出动栏位（用户 10-23）：空中栏位（战斗机/直升机共用）或轰炸机栏位里正在飞的一架。
 * 空栏位不存行；type 为 CampaignSiege 的机种下标。顶层类，存档行。
 */
public final class SiegeSlot {
    public boolean bomber;
    public int type;
    public UUID unit;
    /** 到达据点附近的时刻（-1 = 还在路上）、最近一次有合适目标的时刻：到达后 3 分钟没目标就返航换机种。 */
    public long arrivedAt=-1,lastTarget;

    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putBoolean("b",bomber);t.putInt("k",type);if(unit!=null)t.putUUID("u",unit);t.putLong("a",arrivedAt);t.putLong("t",lastTarget);return t;}
    public static SiegeSlot load(CompoundTag t){SiegeSlot s=new SiegeSlot();s.bomber=t.getBoolean("b");s.type=t.getInt("k");if(t.hasUUID("u"))s.unit=t.getUUID("u");s.arrivedAt=t.getLong("a");s.lastTarget=t.getLong("t");
        if(s.type<0||s.type>=CampaignSiege.TYPES)throw new IllegalArgumentException("Invalid siege slot");return s;}
}
