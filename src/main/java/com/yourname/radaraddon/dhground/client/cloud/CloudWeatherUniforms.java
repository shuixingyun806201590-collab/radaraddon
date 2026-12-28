package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.client.FalloutTint;
import com.yourname.radaraddon.weather.WeatherImpulse;
import com.yourname.radaraddon.weather.WeatherTimeline;
import com.yourname.radaraddon.weather.client.WeatherClientState;
import com.yourname.radaraddon.weather.client.CloudImpulseHistory;
import com.yourname.radaraddon.weather.client.AtmosphereMixer;
import net.minecraft.world.phys.Vec3;

/** Reused uniform names, bounded number of impulses, camera-relative coordinates before float conversion. */
final class CloudWeatherUniforms {
    // Match depth.glsl REACH for density and slanted ground-shadow rays.
    private static final int CLOUD_REACH = 64_000;
    private static final String[] CENTERS=new String[WeatherTimeline.LIMIT],SHAPES=new String[WeatherTimeline.LIMIT];
    static{for(int i=0;i<WeatherTimeline.LIMIT;i++){CENTERS[i]="ImpulseCenterAge["+i+"]";SHAPES[i]="ImpulseRadiusStrength["+i+"]";}}
    // Same limit as CampaignNuke.MAX_RUINS. Capture the real terrain discs, never respirator towns.
    private static final float[] FALLOUT = new float[32 * 4];

    private CloudWeatherUniforms(){}

    private static void bindFallout(CloudProgram shader, Vec3 camera) {
        int count = 0;
        float minX=Float.MAX_VALUE, minZ=Float.MAX_VALUE, maxX=-Float.MAX_VALUE, maxZ=-Float.MAX_VALUE;
        for (int i=0, n=FalloutTint.zoneCount(); i<n && count<FALLOUT.length/4; ++i) {
            var zone=FalloutTint.zone(i);
            double dx=zone.x()-camera.x, dz=zone.z()-camera.z, reach=CLOUD_REACH+zone.radius();
            if (dx*dx+dz*dz>reach*reach) continue;
            int offset=count++ * 4;
            float x=(float)dx, z=(float)dz, r=(float)zone.radius();
            FALLOUT[offset]=x;
            FALLOUT[offset+1]=z;
            FALLOUT[offset+2]=r;
            FALLOUT[offset+3]=(float)zone.strength(zone.x(),zone.z());
            minX=Math.min(minX,x-r); minZ=Math.min(minZ,z-r);
            maxX=Math.max(maxX,x+r); maxZ=Math.max(maxZ,z+r);
        }
        shader.integer("FalloutCount",count);
        if (count>0) {
            shader.quartets("FalloutCells[0]",FALLOUT);
            shader.quartet("FalloutBounds",minX,minZ,maxX,maxZ);
        }
    }
    static void bindImpulses(CloudProgram shader,Vec3 camera,long tick,double partial){
        var timeline=WeatherClientState.cloudImpulses();int count=0;
        for(int i=0;i<timeline.size();i++){
            WeatherImpulse event=timeline.get(i);double age=event.age(tick,partial);
            double dx=event.x()-camera.x,dz=event.z()-camera.z,reach=CLOUD_REACH+event.radius()+500;
            if(age<0 || age>=CloudImpulseHistory.SECONDS || dx*dx+dz*dz>reach*reach)continue;
            shader.quartet(CENTERS[count],(float)dx,(float)event.y(),(float)dz,(float)age);
            shader.pair(SHAPES[count],event.radius(),event.strength());count++;
        }
        shader.integer("ImpulseCount",count);
    }
    static void bind(CloudProgram shader,Vec3 camera,long tick,double partial){
        bindImpulses(shader,camera,tick,partial);
        bindFallout(shader,camera);
        shader.integer("RainEnabled",RegionalPrecipitationRenderer.active()?1:0);
        var air = com.yourname.radaraddon.weather.client.WeatherAtmosphere.distant();
        shader.quartet("RainFog", air.red, air.green, air.blue, air.rainWeight);
        shader.quartet("RainGrade", air.near, air.far, air.saturation, air.brightness);
        shader.quartet("FalloutHaze", air.ashWeight, air.sunWeight,
                AtmosphereMixer.ASH_NEAR, AtmosphereMixer.ASH_SCALE);
        StormWeatherVisual.bind(shader,camera,tick,partial);
    }
    static float historyRetain(long tick,double partial){
        if(StormWeatherVisual.flashing())return .15f;
        var timeline=WeatherClientState.timeline();
        for(int i=0;i<timeline.size();i++){double age=timeline.get(i).age(tick,partial);if(age>=0&&age<3)return .15f;}
        return 1;
    }
}
