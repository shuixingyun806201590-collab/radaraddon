package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Extra state only for airport sorties. The campaign still owns the hull and its identity. */
final class AirMission {
    static final int INTERCEPT=1, BOMBS=2, ARM=3, ESCORT=4, SUPPORT=5, HIGH=6;
    int role, zone, base, town=-1, index;
    long flight, departure, airborneAt, nextRedirect, endAt;
    UUID assigned;
    Vec3 runway=Vec3.ZERO, area=Vec3.ZERO;
    // Only dispatch spacing uses the original point. Search and navigation keep the coarse area.
    Vec3 dispatchPoint;
    Vec3 spacingPoint(){
        return dispatchPoint!=null && area.equals(AirCommand.coarse(dispatchPoint)) ? dispatchPoint : area;
    }
    boolean approached,defense,holding;
    boolean intercept(){return role==INTERCEPT||role==HIGH;}
    double spawnMs;
    long searchUntil;
    int landingTick;
    Vec3 entry=Vec3.ZERO, tangent=Vec3.ZERO;
    double touchdown;

    boolean raid(){return role==BOMBS || role==ARM;}
    boolean fighter(){return role==INTERCEPT || role==ESCORT || role==HIGH;}
    boolean taxi(){return airborneAt==0;}
    CompoundTag save(){
        CompoundTag t=new CompoundTag();
        t.putInt("role",role); t.putInt("zone",zone); t.putInt("base",base); t.putInt("town",town);
        t.putInt("index",index); t.putLong("flight",flight); t.putLong("departure",departure);
        t.putLong("airborne",airborneAt); t.putLong("next",nextRedirect); t.putLong("end",endAt);
        if(assigned!=null)t.putUUID("assigned",assigned);
        if(dispatchPoint!=null)CampaignUnit.vector(t,"dispatch",dispatchPoint);
        CampaignUnit.vector(t,"axis",runway); CampaignUnit.vector(t,"area",area);
        t.putBoolean("approached",approached);
        if(defense)t.putBoolean("defense",true);
        if(holding)t.putBoolean("holding",true);
        if(searchUntil>0)t.putLong("searchUntil",searchUntil);
        if(landingTick>0){
            t.putInt("landingTick",landingTick);
            CampaignUnit.vector(t,"entry",entry); CampaignUnit.vector(t,"tangent",tangent);
            t.putDouble("touchdown",touchdown);
        }
        return t;
    }
    static AirMission read(CompoundTag t){
        AirMission m=new AirMission();
        m.role=t.getInt("role"); m.zone=t.getInt("zone"); m.base=t.getInt("base"); m.town=t.getInt("town");
        m.index=t.getInt("index"); m.flight=t.getLong("flight"); m.departure=t.getLong("departure");
        m.airborneAt=t.getLong("airborne"); m.nextRedirect=t.getLong("next"); m.endAt=t.getLong("end");
        if(t.hasUUID("assigned"))m.assigned=t.getUUID("assigned");
        if(t.contains("dispatchx"))m.dispatchPoint=CampaignUnit.vector(t,"dispatch");
        m.runway=CampaignUnit.vector(t,"axis"); m.area=CampaignUnit.vector(t,"area"); m.approached=t.getBoolean("approached");
        m.defense=m.intercept()&&t.getBoolean("defense");m.holding=m.intercept()&&t.getBoolean("holding");
        if(m.role<1||m.role>HIGH||m.zone<0||m.zone>=4||m.base<0||m.base>=64||m.town< -1||m.town>=64||
                !Double.isFinite(m.area.lengthSqr())||Math.abs(m.runway.lengthSqr()-1)>.001||!Double.isFinite(m.runway.lengthSqr()))
            throw new IllegalArgumentException("Invalid airport mission");
        m.searchUntil=t.getLong("searchUntil");
        if(t.contains("landingTick")){
            m.entry=CampaignUnit.vector(t,"entry"); m.tangent=CampaignUnit.vector(t,"tangent");
            m.touchdown=t.getDouble("touchdown");
            int tick=t.getInt("landingTick");
            if(tick>0&&tick<=AirRoute.STOP+1&&m.touchdown>=20&&m.touchdown<=300&&
                    Double.isFinite(m.entry.lengthSqr())&&m.tangent.lengthSqr()<=1.001)m.landingTick=tick;
        }
        return m;
    }
}
