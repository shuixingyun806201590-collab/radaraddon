package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Extra state only for airport sorties. The campaign still owns the hull and its identity. */
final class AirMission {
    static final int INTERCEPT=1, BOMBS=2, ARM=3, ESCORT=4;
    int role, zone, base, town=-1, index;
    long flight, departure, airborneAt, nextRedirect, endAt;
    UUID assigned;
    Vec3 runway=Vec3.ZERO, area=Vec3.ZERO;
    boolean approached;
    double spawnMs;

    boolean fighter(){return role==INTERCEPT || role==ESCORT;}
    boolean taxi(){return airborneAt==0;}
    CompoundTag save(){
        CompoundTag t=new CompoundTag();
        t.putInt("role",role); t.putInt("zone",zone); t.putInt("base",base); t.putInt("town",town);
        t.putInt("index",index); t.putLong("flight",flight); t.putLong("departure",departure);
        t.putLong("airborne",airborneAt); t.putLong("next",nextRedirect); t.putLong("end",endAt);
        if(assigned!=null)t.putUUID("assigned",assigned);
        CampaignUnit.vector(t,"axis",runway); CampaignUnit.vector(t,"area",area);
        t.putBoolean("approached",approached);
        return t;
    }
    static AirMission read(CompoundTag t){
        AirMission m=new AirMission();
        m.role=t.getInt("role"); m.zone=t.getInt("zone"); m.base=t.getInt("base"); m.town=t.getInt("town");
        m.index=t.getInt("index"); m.flight=t.getLong("flight"); m.departure=t.getLong("departure");
        m.airborneAt=t.getLong("airborne"); m.nextRedirect=t.getLong("next"); m.endAt=t.getLong("end");
        if(t.hasUUID("assigned"))m.assigned=t.getUUID("assigned");
        m.runway=CampaignUnit.vector(t,"axis"); m.area=CampaignUnit.vector(t,"area"); m.approached=t.getBoolean("approached");
        if(m.role<1||m.role>4||m.zone<0||m.zone>=4||m.base<0||m.base>=64||m.town< -1||m.town>=64||
                !Double.isFinite(m.area.lengthSqr())||Math.abs(m.runway.lengthSqr()-1)>.001||!Double.isFinite(m.runway.lengthSqr()))
            throw new IllegalArgumentException("Invalid airport mission");
        return m;
    }
}
