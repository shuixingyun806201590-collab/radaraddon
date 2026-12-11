package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.WeatherClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import java.nio.file.Files;
import java.nio.file.Path;

/** Uses actual authored shape, production weather/column/coverage and prepare. */
public final class RealSkyColumnChecks {
    private static int checks;
    private static void ok(boolean condition, String message) {
        checks++; if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        byte[] shape=Files.readAllBytes(Path.of(args[0]));
        StormCloudFootprint.install(shape);
        var mc=Minecraft.getInstance();mc.level=new ClientLevel();
        RegionalWeatherAccess.enabled=CumulusRenderer.enabled=WeatherClientState.enabled=true;
        RegionalWeatherAccess.realField=true;
        StormFlash[] events=new StormFlash[4];for(int i=0;i<4;i++)events[i]=new StormFlash();
        WeatherSample sample=new WeatherSample();
        Vec3 chosen=null;StormFlash source=null;long tick=-1;int candidates=0;
        double[] radii={0,125,250,500,1000,1500,2000};
        search:for(long t=1000;t<5000;t++) {
            mc.level.time=t;
            int count=StormFlashField.fill(t,-494802,-247838,events,sample);
            for(int n=0;n<count;n++)if(events[n].intensity(t,.5)>.28f) {
                for(double r:radii)for(int angle=0;angle<(r==0?1:16);angle++) {
                    double a=angle*Math.PI/8;
                    Vec3 eye=new Vec3(events[n].x+Math.cos(a)*r,64,events[n].z+Math.sin(a)*r);
                    candidates++;
                    if(StormSkyFlashCoverage.allows(mc.level,t,events[n],eye)) {
                        chosen=eye;source=events[n];tick=t;break search;
                    }
                }
            }
        }
        ok(chosen!=null,"real authored shape and regional field admit a nearby storm column");
        mc.gameRenderer.getMainCamera().position=chosen;mc.level.time=tick;
        StormWeatherVisual.prepare(new RenderLevelStageEvent());
        ok(mc.level.flash==2&&mc.level.writes==1,"actual prepare preserves a real near-cloud sky flash");
        StormWeatherVisual.suspend();mc.level.flash=mc.level.writes=0;
        mc.gameRenderer.getMainCamera().position=new Vec3(chosen.x,10000,chosen.z);
        StormWeatherVisual.prepare(new RenderLevelStageEvent());
        ok(mc.level.flash==0&&mc.level.writes==0,"same real storm cannot globally brighten a camera above it");
        StormWeatherVisual.suspend();mc.level.flash=mc.level.writes=0;
        StormCloudFootprint.clear();mc.gameRenderer.getMainCamera().position=chosen;
        StormWeatherVisual.prepare(new RenderLevelStageEvent());
        ok(mc.level.flash==0&&mc.level.writes==0,"cleared real shape blocks global lighting until reinstall");
        System.out.printf(java.util.Locale.ROOT,
                "{\"checks\":%d,\"candidates\":%d,\"tick\":%d,\"source\":[%.9f,%.9f,%.9f],\"camera\":[%.9f,%.9f,%.9f],\"real_shape\":true,\"real_weather\":true,\"game_runtime\":false}%n",
                checks,candidates,tick,source.x,source.y,source.z,chosen.x,chosen.y,chosen.z);
    }
}
