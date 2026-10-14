package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.flight.prediction.*;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.UUID;

/** Frozen/unwired (C2). Server-side snapshot boundary; all dimensions share one lazily started prediction worker. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionPredictions {
    private static FlightPredictionService service;
    private static UUID session=UUID.randomUUID();
    private MunitionPredictions() {}
    /** Main thread only. Call at most 5 Hz for the currently requested launch, outside render. */
    public static PredictionKey request(ServerLevel level,UUID id,long version,int ticks,PredictionTerrain terrain) {
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread())return null;
        MunitionRuntime runtime=MunitionRuntime.find(level);
        if(runtime==null)return null;
        MunitionRecord record=null;
        for(MunitionRecord candidate:runtime.records())if(candidate.id.equals(id)) { record=candidate; break; }
        if(record==null||record.terminated||record.pendingImpact)return null;
        PredictionKey key=new PredictionKey(session,level.dimension().location().toString(),id);
        long now=level.getGameTime();
        PredictionRequest request=new PredictionRequest(key,version,record.generation,level.getSeed(),record.lastTick==now?now+1:now,
            ticks,record.profile,record.state,record.command,record.environment,terrain);
        if(service==null)service=new FlightPredictionService();
        return service.submit(request)?key:null;
    }
    /** Pre-release snapshot supplied by a launcher/HUD request handler, never by a render callback.
     * Reuse launchKey across views of the same proposed launch; advance version when its inputs change.
     */
    public static PredictionKey requestLaunch(ServerLevel level,UUID launchKey,long generation,long version,int ticks,
            MunitionProfile profile,MunitionState state,FlightCommand command,EnvironmentSnapshot environment,
            PredictionTerrain terrain) {
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread())return null;
        PredictionKey key=new PredictionKey(session,level.dimension().location().toString(),launchKey);
        PredictionRequest request=new PredictionRequest(key,version,generation,level.getSeed(),level.getGameTime()+1,
            ticks,profile,state,command,environment,terrain);
        if(service==null)service=new FlightPredictionService();
        return service.submit(request)?key:null;
    }
    /** Read on the server; returning null means missing, superseded or expired. No world access. */
    public static PredictionResult poll(PredictionKey key,long generation,long version,long maxAgeNanos) {
        return service==null?null:service.poll(key,generation,version,maxAgeNanos);
    }
    public static void cancel(PredictionKey key) { if(service!=null)service.cancel(key); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(service!=null && event.getLevel() instanceof ServerLevel level)
            service.clearDimension(session,level.dimension().location().toString());
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        if(service!=null)service.close(); service=null; session=UUID.randomUUID();
    }
}
