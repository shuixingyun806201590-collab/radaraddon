package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** A single animated Bread atlas sprite. World positions stay independent of the render far plane. */
final class EscapeBillow {
    final int style,life;
    final long birth;
    final Vec3 origin,drift;
    final double size,rotation;
    double distance;
    EscapeBillow(int style,long birth,int life,Vec3 origin,Vec3 drift,double size,double rotation){
        this.style=style;this.birth=birth;this.life=life;
        this.origin=origin;this.drift=drift;this.size=size;this.rotation=rotation;
    }
}
