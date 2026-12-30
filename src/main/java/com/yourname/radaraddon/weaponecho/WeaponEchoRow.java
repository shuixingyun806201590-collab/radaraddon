package com.yourname.radaraddon.weaponecho;
import java.util.UUID;

/** Presentation pose: velocity in blocks/tick, angles in degrees. */
public record WeaponEchoRow(UUID id,int typeId,double x,double y,double z,float vx,float vy,float vz,
                            float yRot,float xRot,byte flags,byte whistleTier) implements WeaponEchoPose {
    public WeaponEchoRow(UUID id,int typeId,double x,double y,double z,float vx,float vy,float vz,
                         float yRot,float xRot,byte flags) {
        this(id,typeId,x,y,z,vx,vy,vz,yRot,xRot,flags,(byte)0);
    }
    @Override public WeaponEchoRow snapshot() { return this; }
}
