package com.yourname.radaraddon.weaponecho;
import java.util.UUID;

/** Render-only pose: velocity in blocks/tick, angles in degrees. */
public record WeaponEchoRow(UUID id,int typeId,double x,double y,double z,float vx,float vy,float vz,
                            float yRot,float xRot,byte flags) implements WeaponEchoPose {
    @Override public WeaponEchoRow snapshot() { return this; }
}
