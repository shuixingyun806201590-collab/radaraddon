package com.yourname.radaraddon.weaponecho;
import java.util.UUID;

/** Render-only pose: velocity in blocks/tick, angles in degrees. */
public record WeaponEchoRow(UUID id,int typeId,double x,double y,double z,float vx,float vy,float vz,
                            float yRot,float xRot,byte flags) {
    public boolean valid(){
        return id!=null&&typeId>=0&&WeaponEchoPolicy.validPosition(x,y,z)
                &&Float.isFinite(vx)&&Float.isFinite(vy)&&Float.isFinite(vz)
                &&Float.isFinite(yRot)&&Float.isFinite(xRot)&&(flags&~1)==0;
    }
}
