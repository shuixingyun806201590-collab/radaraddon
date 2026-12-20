package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.WeatherImpulse;
import com.yourname.radaraddon.weather.WeatherTimeline;
import com.yourname.radaraddon.weather.client.WeatherClientState;
import net.minecraft.world.phys.Vec3;

/** Reused uniform names, bounded number of impulses, camera-relative coordinates before float conversion. */
final class CloudWeatherUniforms {
    // Match depth.glsl REACH for density and slanted ground-shadow rays.
    private static final int CLOUD_REACH = 64_000;
    private static final String[] CENTERS=new String[WeatherTimeline.LIMIT],SHAPES=new String[WeatherTimeline.LIMIT];
    static{for(int i=0;i<WeatherTimeline.LIMIT;i++){CENTERS[i]="ImpulseCenterAge["+i+"]";SHAPES[i]="ImpulseRadiusStrength["+i+"]";}}
    private static final com.yourname.radaraddon.weather.StormCell CELL=new com.yourname.radaraddon.weather.StormCell();
    private CloudWeatherUniforms(){}
    static void bind(CloudProgram shader,Vec3 camera,long tick,double partial){
        var timeline=WeatherClientState.timeline();int count=0;
        for(int i=0;i<timeline.size();i++){
            WeatherImpulse event=timeline.get(i);double age=event.age(tick,partial);
            double dx=event.x()-camera.x,dz=event.z()-camera.z,reach=CLOUD_REACH+event.radius()+500;
            if(age<0 || age>=90 || dx*dx+dz*dz>reach*reach)continue;
            shader.quartet(CENTERS[count],(float)dx,(float)event.y(),(float)dz,(float)age);
            shader.pair(SHAPES[count],event.radius(),event.strength());count++;
        }
        shader.integer("ImpulseCount",count);
        shader.integer("RainEnabled",RegionalPrecipitationRenderer.active()?1:0);
        CELL.locate(tick,partial,camera.x,camera.z);
        double range=Math.hypot(CELL.x-camera.x,CELL.z-camera.z);
        double power=CELL.power*(1-com.yourname.radaraddon.weather.RegionalWeatherField.smooth(4100,5600,range));
        shader.quartet("Cyclone",(float)(CELL.x-camera.x),(float)(CELL.z-camera.z),(float)power,(float)CELL.turn);
        StormWeatherVisual.bind(shader,camera,tick,partial);
    }
    static float historyRetain(long tick,double partial){
        if(StormWeatherVisual.flashing())return .15f;
        var timeline=WeatherClientState.timeline();
        for(int i=0;i<timeline.size();i++){double age=timeline.get(i).age(tick,partial);if(age>=0&&age<3)return .15f;}
        return 1;
    }
}
