package com.yourname.radaraddon.client;
import com.yourname.radaraddon.weaponecho.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

final class WeaponEchoTrack {
    WeaponEchoRow previous,current;
    long previousTick,currentTick,received;
    Entity proxy;
    double x,y,z;
    float yaw,pitch;
    void update(WeaponEchoRow r,long tick,long local){
        if(current==null||current.typeId()!=r.typeId()){previous=r;previousTick=tick;proxy=null;}
        else {previous=current;previousTick=currentTick;}
        current=r;currentTick=tick;received=local;
    }
    void sample(double elapsed){
        double time=currentTick+elapsed-Math.max(2,Math.min(12,currentTick-previousTick+1));
        if(time<=currentTick&&currentTick>previousTick){
            double f=WeaponEchoPolicy.fraction(time,previousTick,currentTick);
            x=Mth.lerp(f,previous.x(),current.x());y=Mth.lerp(f,previous.y(),current.y());z=Mth.lerp(f,previous.z(),current.z());
            yaw=Mth.rotLerp((float)f,previous.yRot(),current.yRot());pitch=Mth.rotLerp((float)f,previous.xRot(),current.xRot());
        }else{
            double dt=Math.max(0,Math.min(2,time-currentTick));
            x=current.x()+current.vx()*dt;y=current.y()+current.vy()*dt;z=current.z()+current.vz()*dt;
            yaw=current.yRot();pitch=current.xRot();
        }
    }
}
