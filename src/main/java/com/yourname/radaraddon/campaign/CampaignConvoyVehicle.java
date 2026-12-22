package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import net.minecraft.nbt.CompoundTag;

/** One persistent convoy identity. A ship id is only its current representation. */
public final class CampaignConvoyVehicle {
    public CampaignUnit unit;
    public int sample;
    final transient ConvoyProgress progress=new ConvoyProgress();
    public long anchor;
    public CompoundTag hull = new CompoundTag();
    public String phase = "VIRTUAL";
    public long quietSince = -1, retryAt;
    public transient GroundTankBuild build;
    public transient int goal = -1;
    public transient boolean restored;
    public CampaignConvoyVehicle(CampaignUnit unit, int sample) { this.unit=unit; this.sample=sample; }
    public CompoundTag save() {
        CompoundTag t=new CompoundTag();t.put("unit",unit.save());t.putInt("sample",sample);
        t.putLong("anchor",anchor);t.put("hull",hull.copy());t.putString("phase",phase);
        t.putLong("quiet",quietSince);return t;
    }
    public static CampaignConvoyVehicle load(CompoundTag t) {
        CampaignConvoyVehicle v=new CampaignConvoyVehicle(CampaignUnit.load(t.getCompound("unit")),Math.max(0,t.getInt("sample")));
        v.anchor=t.getLong("anchor");v.hull=t.getCompound("hull").copy();v.phase=t.getString("phase");
        if(v.unit.kind!=CampaignKind.TRUCK)throw new IllegalArgumentException("Non-truck convoy member");
        v.quietSince=-1;return v;
    }
}
