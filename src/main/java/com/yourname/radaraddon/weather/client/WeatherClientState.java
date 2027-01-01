package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.WeatherTimeline;
import com.yourname.radaraddon.weather.net.WeatherSnapshotPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Main-thread snapshot; simulation uses vanilla's server-synchronised game time, never wall-clock age. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WeatherClientState {
    private static final WeatherTimeline TIMELINE=new WeatherTimeline();
    private static final CloudImpulseHistory CLOUDS=new CloudImpulseHistory();
    private static final RainWetness SURFACE=new RainWetness();
    public static float localWetness(){return SURFACE.value();}
    private static ClientLevel world;
    private static WeatherSnapshotPacket pending;
    private static boolean synchronised;
    private static final com.yourname.radaraddon.weather.WeatherSample LOCAL=new com.yourname.radaraddon.weather.WeatherSample();
    private WeatherClientState(){}
    public static void receive(WeatherSnapshotPacket packet){pending=packet;refresh();}
    private static void refresh(){
        var level=Minecraft.getInstance().level;
        if(world!=level){SURFACE.reset();WeatherAtmosphere.reset();TIMELINE.clear();CLOUDS.clear();synchronised=false;world=level;com.yourname.radaraddon.weather.RegionalWeatherAccess.bindClient(level,false);}
        if(level!=null && pending!=null && pending.dimension().equals(level.dimension().location())){
            var snapshot=pending.impulses();
            CLOUDS.update(pending.serverTick(),snapshot);
            TIMELINE.replace(snapshot);com.yourname.radaraddon.weather.RegionalWeatherAccess.bindTimeline(TIMELINE);com.yourname.radaraddon.weather.RegionalWeatherAccess.bindClient(level,pending.regional());pending=null;synchronised=true;
        }
    }
    public static CloudImpulseHistory cloudImpulses(){refresh();return CLOUDS;}
    public static WeatherTimeline timeline(){refresh();return TIMELINE;}
    public static boolean ready(){refresh();return synchronised;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){if(event.phase==TickEvent.Phase.END){refresh();
        var mc=Minecraft.getInstance();if(world!=null&&synchronised){var eye=mc.gameRenderer.getMainCamera().getPosition();
            com.yourname.radaraddon.weather.RegionalWeatherAccess.sample(world,0,eye.x,eye.z,LOCAL);
            float rain=eye.y>com.yourname.radaraddon.weather.RegionalWeatherField.precipitationTop(LOCAL)?0:(float)LOCAL.rain;
            WeatherAtmosphere.tick(world,eye,LOCAL,rain);
            if (com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(world)
                    && com.yourname.radaraddon.weather.WeatherConfig.precipitation()) SURFACE.tick(eye.x,eye.z,rain);
            else SURFACE.reset();
            com.yourname.radaraddon.weather.RegionalWeatherAccess.clientAtmosphere(rain,(float)(LOCAL.storm*rain));}
        if (world != null && !mc.isPaused()) WonderAtmosphereClient.tick(mc,world,
                synchronised && com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(world)
                        ? (float)LOCAL.rain : world.getRainLevel(1));
    }}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){SURFACE.reset();WeatherAtmosphere.reset();world=null;pending=null;synchronised=false;TIMELINE.clear();CLOUDS.clear();com.yourname.radaraddon.weather.RegionalWeatherAccess.bindClient(null,false);com.yourname.radaraddon.weather.RegionalWeatherAccess.bindTimeline(null);}
}
