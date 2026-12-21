package com.yourname.radaraddon.campaign;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;

/** Test convoy route is immutable: a later road replan cannot teleport the vehicles. */
public final class CampaignConvoy {
    public UUID id=UUID.randomUUID();
    public int zone,edge;
    public int mission=-1;
    public boolean reverse;
    public int roadIndex(int sample){return reverse?x.length-1-sample:sample;}
    public int[] x=new int[0],y=new int[0],z=new int[0];
    public final List<CampaignConvoyVehicle> vehicles=new ArrayList<>();
    public long lastCombat=-1;
    public boolean summaryPending;
    public String status="数据态机动";
    public Vec3 point(int sample) {int i=Math.max(0,Math.min(x.length-1,sample));return new Vec3(x[i]+.5,y[i],z[i]+.5);}
    public int alive(){int n=0;for(var v:vehicles)if(v.unit.alive())n++;return n;}
    public CompoundTag save(){
        CompoundTag t=new CompoundTag();t.putUUID("id",id);t.putInt("zone",zone);t.putInt("edge",edge);
        t.putInt("mission",mission);t.putBoolean("reverse",reverse);
        t.putIntArray("x",x);t.putIntArray("y",y);t.putIntArray("z",z);t.putLong("lastCombat",lastCombat);
        t.putBoolean("summaryPending",summaryPending);t.putString("status",status);
        ListTag vs=new ListTag();for(var v:vehicles)vs.add(v.save());t.put("vehicles",vs);return t;
    }
    public static CampaignConvoy load(CompoundTag t){
        CampaignConvoy c=new CampaignConvoy();c.id=t.getUUID("id");c.zone=t.getInt("zone");c.edge=t.getInt("edge");
        c.mission=t.contains("mission")?t.getInt("mission"):-1;c.reverse=t.getBoolean("reverse");
        c.x=t.getIntArray("x");c.y=t.getIntArray("y");c.z=t.getIntArray("z");
        if(c.zone<0||c.zone>=4||c.x.length<128||c.x.length>65536||c.y.length!=c.x.length||c.z.length!=c.x.length)throw new IllegalArgumentException("Invalid convoy route");
        ListTag list=t.getList("vehicles",10);if(list.isEmpty()||list.size()>3)throw new IllegalArgumentException("Convoy too large");
        for(Tag a:list){var v=CampaignConvoyVehicle.load((CompoundTag)a);if(v.sample>=c.x.length)throw new IllegalArgumentException("Invalid convoy position");c.vehicles.add(v);}
        c.lastCombat=t.getLong("lastCombat");c.summaryPending=t.getBoolean("summaryPending");c.status=t.getString("status");return c;
    }
}
