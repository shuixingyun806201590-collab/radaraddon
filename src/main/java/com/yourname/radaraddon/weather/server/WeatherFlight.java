package com.yourname.radaraddon.weather.server;

import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only a live, mounted, moving hull with a measured ground clearance can receive a gust. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WeatherFlight {
    private WeatherFlight(){}
    private static int ground(ServerLevel l,double x,double z){
        int i=(int)Math.floor(x),j=(int)Math.floor(z);
        var chunk=RegionalWeatherAccess.loaded(l,i,j);
        return chunk==null?Integer.MIN_VALUE:chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,i&15,j&15);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event){
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel l)
                ||l.getGameTime()%4!=0 || !WeatherConfig.flight() || !RegionalWeatherAccess.enabled(l))return;
        HashSet<Long> seen=null;
        for(var rider:l.players()){
            if(!rider.isPassenger()||rider.isSpectator()||!rider.isAlive())continue;
            var hull=VsPhysics.seatedShip(rider);
            if(hull==null)continue;
            long id=VsPhysics.shipId(hull);
            if(seen==null)seen=new HashSet<>();
            if(!seen.add(id)||VsPhysics.isStaticHeld(id)||VsPhysics.isStaticNow(hull))continue;
            Vec3 velocity=VsPhysics.linearVelocity(hull),pos=VsPhysics.worldPos(hull);
            if(pos==null||!Double.isFinite(pos.lengthSqr())||!Double.isFinite(velocity.lengthSqr())
                    ||velocity.horizontalDistanceSqr()<144||pos.y>3600||pos.y<l.getSeaLevel()+24)continue;
            var box=VsPhysics.worldBounds(hull);
            int floor=ground(l,pos.x,pos.z);
            if(floor==Integer.MIN_VALUE || box==null || box.minY-floor<24)continue;
            var s=new WeatherSample();
            RegionalWeatherAccess.sample(l,0,pos.x,pos.z,s);
            long t=l.getGameTime();
            double wx=Atmosphere.windX(t,pos.x,pos.z,pos.y,s),wz=Atmosphere.windZ(t,pos.x,pos.z,pos.y,s);
            double speed=Math.max(1,Math.hypot(wx,wz));
            int upstream=ground(l,pos.x-32*wx/speed,pos.z-32*wz/speed);
            double lift=upstream==Integer.MIN_VALUE?0:Math.tanh((floor-upstream)/15.)*Math.exp(-(pos.y-floor)/130.);
            double turbulence=Atmosphere.strength(s)*(1-RegionalWeatherField.smooth(2300,3400,pos.y));
            var cell=new StormCell();cell.locate(t,0,pos.x,pos.z);
            double funnel=cell.local(pos.x,pos.z)*(1-RegionalWeatherField.smooth(250,700,pos.y));
            double gust=Atmosphere.gust(t,pos.x,pos.z)*(.004+.036*turbulence+.016*funnel);
            double vertical=.026*lift+gust+.011*turbulence*(s.variation-.5);
            // At most 0.06 m/s per 200 ms. Oscillate rather than accumulating a constant lateral push.
            double cross=.0015*Math.sin(Math.floorMod(t,320)*Math.PI/160);
            Vec3 dv=new Vec3(cross*wx+.35*gust,vertical,cross*wz-.35*gust);
            if(dv.lengthSqr()>.0036)dv=dv.normalize().scale(.06);
            if(dv.lengthSqr()>1e-7)VsPhysics.applyDeltaV(hull,dv);
        }
    }
}
