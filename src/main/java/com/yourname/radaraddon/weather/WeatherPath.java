package com.yourname.radaraddon.weather;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Server-only optical depth and the world-space TAOV adapter. */
public final class WeatherPath {
    private WeatherPath(){}
    private static final ThreadLocal<WeatherSample> POINT=ThreadLocal.withInitial(WeatherSample::new);
    private static final ThreadLocal<WeatherSample> PAST=ThreadLocal.withInitial(WeatherSample::new);
    public static double depth(ServerLevel l,Vec3 a,Vec3 b,boolean thermal){
        double length=a.distanceTo(b);
        if(length<1 || Math.min(a.y,b.y)>3400)return 1;
        int steps=Math.max(1,Math.min(16,(int)Math.ceil(length/360)));
        WeatherSample s=POINT.get();
        double optical=0;
        for(int i=0;i<steps;i++){
            double f=(i+.5)/steps,y=a.y+(b.y-a.y)*f;
            RegionalWeatherAccess.sample(l,0,a.x+(b.x-a.x)*f,a.z+(b.z-a.z)*f,s);
            optical+=Atmosphere.extinction(s,y,l.getSeaLevel());
        }
        return Math.exp(-length*optical/steps*(thermal?.65:1));
    }
    // Accessed by name from optional foreign mixins. Never sample shipyard coordinates.
    public static double multiplier(BlockEntity tile,double wet,double thunder,boolean roll){
        if(!(tile.getLevel() instanceof ServerLevel l)||!RegionalWeatherAccess.enabled(l))return Double.NaN;
        Vec3 p=Vec3.atCenterOf(tile.getBlockPos());
        Object ship=VsPhysics.shipAt(l,tile.getBlockPos());
        if(ship!=null)p=VsPhysics.pointToWorld(ship,p,false);
        else if(VsPhysics.isShipyardBlock(l,tile.getBlockPos()))return Double.NaN;
        if(p==null || !Double.isFinite(p.lengthSqr()))return Double.NaN;
        var s=POINT.get();
        RegionalWeatherAccess.sample(l,0,p.x,p.z,s);
        double r=Atmosphere.rain(s,p.y);
        double effect=1+(wet-1)*r+(thunder-wet)*s.storm*r;
        if(roll){
            double sea=Atmosphere.memory(l.getGameTime(),p.x,p.z,s,true,PAST.get());
            effect=Math.max(effect,.92+.58*sea);
        }
        return effect;
    }
}
